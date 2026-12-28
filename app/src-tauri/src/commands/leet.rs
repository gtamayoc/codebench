//! Modo Leet: sesiones, fichas, ejecución, casos, generador y comparador.
//!
//! Las sesiones viajan como el mismo JSON con el que se guardan, así la interfaz usa los nombres del archivo.

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicUsize, Ordering};

use codebench_core::clipboard;
use codebench_core::compare::{self, REPETITIONS, Row};
use codebench_core::engine::{
    CaseResult, CaseStatus, Engine, Environment, Execution, Language, Progress, RUN_TIMEOUT,
    Status, Suite, TestReport,
};
use codebench_core::generator;
use codebench_core::history::{self, History};
use codebench_core::i18n::Arg;
use codebench_core::json::{self, Value};
use codebench_core::problem::{Signature, TestCase};
use codebench_core::problem_file::{self, FetchError, Imported};
use codebench_core::process::Cancel;
use codebench_core::project::Problem;
use codebench_core::sample;
use codebench_core::session::{self, Session};
use codebench_core::store::{self, SessionStore};
use codebench_core::tools::{self, Jdk, Kotlinc, SystemEnv};
use codebench_core::typed;
use serde::{Deserialize, Serialize};
use tauri::ipc::Channel;
use tauri::{AppHandle, Manager, State, WebviewWindow};
use tauri_plugin_dialog::DialogExt;

use super::judge;
use crate::state::{App, lock};

pub(super) const MAIN_CLASS: &str = "Solution";

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Summary {
    id: String,
    name: String,
    updated_at: i64,
    cases: usize,
    versions: usize,
    origin: String,
}

impl From<&Session> for Summary {
    fn from(session: &Session) -> Self {
        Self {
            id: session.id.clone(),
            name: session.name.clone(),
            updated_at: session.updated_at,
            cases: session.cases.len(),
            versions: session.versions.len(),
            origin: session.origin.clone(),
        }
    }
}

fn sessions(app: &App) -> SessionStore {
    SessionStore::new(&app.data.workspace(), app.log.clone())
}

pub(super) fn problem(key: &'static str, arg: impl ToString) -> Problem {
    Problem {
        key,
        arg: arg.to_string(),
    }
}

/// Un aviso que ya es texto legible.
pub(super) fn message(text: impl ToString) -> Problem {
    problem("error.message", text)
}

fn text_of(session: &Session) -> String {
    json::write(&session.to_json())
}

pub(super) fn session_of(text: &str) -> Result<Session, Problem> {
    let value = json::parse(text).map_err(message)?;
    Session::from_json(&value).map_err(message)
}

fn remember(app: &App, clean_exit: bool, id: Option<&str>) {
    let state = store::State {
        clean_exit,
        last_session_id: id.map(str::to_owned),
    };
    if let Err(error) = sessions(app).write_state(&state) {
        app.log.error("No se pudo guardar el estado", error);
    }
}

// ── Sesiones ─────────────────────────────────────────────────────

/// La sesión que quedó abierta si la app no se cerró bien.
#[tauri::command(async)]
pub fn leet_start(app: State<App>) -> Option<String> {
    let store = sessions(&app);
    let state = store.read_state();
    let session = (!state.clean_exit)
        .then(|| store.load(&state.last_session_id?))
        .flatten()?;
    Some(text_of(&session))
}

#[tauri::command(async)]
pub fn list_sessions(app: State<App>) -> Vec<Summary> {
    sessions(&app).list().iter().map(Summary::from).collect()
}

#[tauri::command(async)]
pub fn open_session(app: State<App>, id: &str) -> Result<String, Problem> {
    let session = sessions(&app)
        .load(id)
        .ok_or_else(|| problem("onlicode.openFailed", id))?;
    remember(&app, false, Some(id));
    Ok(text_of(&session))
}

/// Guarda la sesión con la fecha de ahora, que devuelve.
#[tauri::command(async)]
pub fn save_session(app: State<App>, session: &str) -> Result<i64, Problem> {
    let mut session = session_of(session)?;
    session.updated_at = session::now_ms();
    sessions(&app)
        .save(&session)
        .map_err(|_| problem("status.saveFailed", ""))?;
    judge::keep_arrived(&app, &session.id)?;
    remember(&app, false, Some(&session.id));
    Ok(session.updated_at)
}

#[tauri::command(async)]
pub fn close_session(app: State<App>, id: Option<String>) {
    remember(&app, true, id.as_deref());
}

#[tauri::command(async)]
pub fn delete_session(app: State<App>, id: &str) -> Result<(), Problem> {
    sessions(&app)
        .delete(id)
        .map_err(|error| message(error.to_string()))?;
    judge::delete_all(&app, id)
}

// ── Problema nuevo ───────────────────────────────────────────────

/// Una ficha nueva, todavía sin guardar: en blanco o la de ejemplo.
#[tauri::command(async)]
pub fn new_session(app: State<App>, sample: bool) -> String {
    // Lo que trajera una ficha descartada ya no hace falta.
    lock(&app.arrived_judges).clear();
    if !sample {
        return text_of(&Session::blank(""));
    }
    let (session, judge) = sample::ready(app.texts.get("leet.sample"), app.texts);
    let judge = Some(judge);
    received(&app, Imported { session, judge })
}

#[tauri::command(async)]
pub fn sample_of(app: State<App>, language: &str) -> (String, Vec<CaseInput>) {
    let cases = session::default_cases(language, app.texts);
    let cases = cases
        .iter()
        .map(|case| CaseInput {
            name: case.name.clone(),
            input: case.input.clone(),
            expected: case.expected.clone(),
        })
        .collect();
    (session::sample_code(language).to_owned(), cases)
}

#[derive(Serialize)]
pub struct CaseInput {
    name: String,
    input: String,
    expected: String,
}

/// `None` si se cancela.
#[tauri::command]
pub async fn import_problem(
    window: WebviewWindow,
    app: State<'_, App>,
) -> Result<Option<String>, Problem> {
    let Some(picked) = window
        .dialog()
        .file()
        .set_parent(&window)
        .blocking_pick_file()
    else {
        return Ok(None);
    };
    let path = picked.into_path().map_err(|e| message(e.to_string()))?;
    let text = std::fs::read_to_string(&path).map_err(|error| {
        app.log.error("No se pudo leer una ficha", path.display());
        message(error)
    })?;
    let imported = problem_file::import(&text).map_err(message)?;
    Ok(Some(received(&app, imported)))
}

/// La sesión de una ficha. Sus casos juez esperan a que se guarde: pueden pesar demasiado para la interfaz.
fn received(app: &App, imported: Imported) -> String {
    if let Some(judge) = imported.judge {
        lock(&app.arrived_judges).insert(imported.session.id.clone(), judge);
    }
    text_of(&imported.session)
}

#[tauri::command(async)]
pub fn fetch_problem(app: State<App>, url: &str) -> Result<String, Problem> {
    match problem_file::fetch(url) {
        Ok(imported) => Ok(received(&app, imported)),
        Err(error) => Err(match error {
            FetchError::InvalidUrl => problem("leet.fetchInvalidUrl", ""),
            FetchError::Network(detail) => problem("leet.fetchNetwork", detail),
            FetchError::Http(status) => problem("leet.fetchHttp", status),
            FetchError::Html => problem("leet.fetchHtml", ""),
            FetchError::TooLarge => problem("leet.fetchTooLarge", ""),
            FetchError::Incompatible => problem("leet.fetchIncompatible", ""),
            FetchError::Invalid(detail) => problem("leet.fetchInvalid", detail),
        }),
    }
}

#[derive(Serialize)]
pub struct LeetCodeLink {
    origin: String,
    title: String,
    saved: Vec<Summary>,
}

/// Un enlace de leetcode.com no se descarga: se normaliza y se buscan las prácticas guardadas. `None` si no lo es.
#[tauri::command(async)]
pub fn leetcode_link(app: State<App>, url: &str) -> Result<Option<LeetCodeLink>, Problem> {
    if !problem_file::is_leetcode(url.trim()) {
        return Ok(None);
    }
    let origin = problem_file::canonical_leetcode(url.trim()).map_err(message)?;
    let slug = origin
        .trim_end_matches('/')
        .rsplit('/')
        .next()
        .unwrap_or_default();
    let saved = sessions(&app)
        .list()
        .iter()
        .filter(|session| session.origin == origin)
        .map(Summary::from)
        .collect();
    Ok(Some(LeetCodeLink {
        title: slug.replace('-', " "),
        origin,
        saved,
    }))
}

#[tauri::command(async)]
pub fn read_clipboard() -> Option<String> {
    clipboard::read_text()
}

/// La firma escrita en la ficha, como JSON; `None` si no hay texto.
#[tauri::command(async)]
pub fn parse_signature(app: State<App>, text: &str) -> Result<Option<String>, String> {
    let signature = Signature::parse(text, app.texts.get("leet.signature"))
        .map_err(|error| error.to_string())?;
    Ok(signature.map(|s| json::write(&s.to_json())))
}

/// Los casos tipados cuyos datos no encajan con la firma: (id, por qué).
#[tauri::command(async)]
pub fn check_cases(session: &str) -> Vec<(String, String)> {
    let Ok(session) = session_of(session) else {
        return Vec::new();
    };
    let invalid = |case: &TestCase| {
        let Some(signature) = &session.signature else {
            return Some(String::new());
        };
        let expected = case.has_expected.then_some(case.expected.as_str());
        typed::validate(signature, &case.input, expected)
            .err()
            .map(|error| error.to_string())
    };
    let typed_cases = session.cases.iter().filter(|case| case.data);
    typed_cases
        .filter_map(|case| Some((case.id.clone(), invalid(case)?)))
        .collect()
}

/// Los pares `nombre = valor` de una entrada, para rellenar el campo de cada parámetro.
#[tauri::command(async)]
pub fn input_fields(input: &str) -> Vec<(String, String)> {
    typed::fields_of(input)
}

/// Guarda la ficha para compartir donde se elija. `false` si se cancela.
#[tauri::command]
pub async fn export_problem(
    window: WebviewWindow,
    app: State<'_, App>,
    session: String,
    file_name: String,
    include_judge: bool,
) -> Result<bool, Problem> {
    let session = session_of(&session)?;
    let text = if include_judge {
        let judge = judge::judges(&app)
            .load(&session.id)
            .filter(|j| !j.is_outdated(session.signature.as_ref(), &session.constraints))
            .ok_or_else(|| problem("judge.outdated", ""))?;
        problem_file::export_with_judge(&session, &judge).map_err(message)?
    } else {
        problem_file::export(&session)
    };
    let Some(picked) = window
        .dialog()
        .file()
        .set_parent(&window)
        .set_file_name(file_name)
        .blocking_save_file()
    else {
        return Ok(false);
    };
    let path = picked.into_path().map_err(|e| message(e.to_string()))?;
    problem_file::write(&path, &text).map_err(message)?;
    Ok(true)
}

// ── Herramientas ─────────────────────────────────────────────────

#[derive(Serialize)]
pub struct Toolchain {
    home: String,
    label: String,
}

fn jdks(app: &App) -> Vec<Jdk> {
    let extra = lock(&app.settings).extra_jdk_folders.clone();
    tools::find_jdks(&SystemEnv::current(), &extra)
}

fn toolchain(app: &App, jdk: &Jdk) -> Toolchain {
    let folder = jdk.home.file_name().unwrap_or(jdk.home.as_os_str());
    Toolchain {
        home: jdk.home.to_string_lossy().into_owned(),
        label: app.texts.format(
            "toolchain.label",
            &[
                Arg::Text(&jdk.version),
                Arg::Text(&folder.to_string_lossy()),
            ],
        ),
    }
}

#[tauri::command(async)]
pub fn toolchains(app: State<App>) -> Vec<Toolchain> {
    jdks(&app).iter().map(|jdk| toolchain(&app, jdk)).collect()
}

/// Si la interfaz debe ofrecer Kotlin: hace falta un JDK 17 o posterior para su compilador.
#[tauri::command(async)]
pub fn kotlin_ready(app: State<App>) -> bool {
    tools::kotlin_compiler(&jdks(&app)).is_some()
}

/// Cuántos JDK nuevos aparecieron en la carpeta elegida; `None` si se cancela.
#[tauri::command]
pub async fn add_jdk_folder(
    window: WebviewWindow,
    app: State<'_, App>,
    title: String,
) -> Result<Option<usize>, Problem> {
    let Some(picked) = window
        .dialog()
        .file()
        .set_parent(&window)
        .set_title(title)
        .blocking_pick_folder()
    else {
        return Ok(None);
    };
    let folder: PathBuf = picked.into_path().map_err(|e| message(e.to_string()))?;
    let before = jdks(&app).len();
    {
        let mut settings = lock(&app.settings);
        settings.add_jdk_folder(&folder);
        // El fallo queda registrado y la carpeta sirve igual hasta cerrar.
        let _ = settings.save(&app.data.workspace(), &app.log);
    }
    Ok(Some(jdks(&app).len().saturating_sub(before)))
}

// ── Ejecución ────────────────────────────────────────────────────

/// Las herramientas de una sesión: su JDK o el primero, y `kotlinc` si es Kotlin.
pub(super) struct Tools {
    language: Language,
    jdk: Option<Jdk>,
    kotlinc: Option<Kotlinc>,
    kotlin_compiler: Option<Jdk>,
}

impl Tools {
    pub(super) fn of(app: &App, session: &Session) -> Self {
        Self::in_language(app, session, &session.language)
    }

    /// La referencia puede estar escrita en otro lenguaje que la solución.
    pub(super) fn in_language(app: &App, session: &Session, language: &str) -> Self {
        let found = jdks(app);
        let (jdk, _) = tools::pick_jdk(&found, session.jdk_home.as_deref());
        let language = Language::from_name(language);
        let kotlinc = (language == Language::Kotlin)
            .then(|| tools::find_kotlinc(&SystemEnv::current()))
            .flatten();
        Self {
            language,
            jdk: jdk.cloned(),
            kotlinc,
            kotlin_compiler: tools::kotlin_compiler(&found).cloned(),
        }
    }

    pub(super) fn environment(&self) -> Environment<'_> {
        Environment {
            language: self.language,
            jdk: self.jdk.as_ref(),
            kotlinc: self.kotlinc.as_ref(),
            kotlin_compiler: self.kotlin_compiler.as_ref(),
        }
    }
}

pub(super) fn engine(app: &App) -> Engine {
    Engine::new(
        app.data.workspace().join("runs"),
        app.texts,
        app.log.clone(),
    )
}

fn suite<'a>(session: &'a Session, source: &'a str, cases: &'a [TestCase]) -> Suite<'a> {
    Suite {
        source,
        class_name: MAIN_CLASS,
        method: session.method.trim(),
        signature: session.signature.as_ref(),
        cases,
    }
}

pub(super) fn record(app: &App, execution: &history::Execution) {
    if let Some(history) = app
        .history
        .get_or_init(|| History::open(&app.data.workspace(), app.log.clone()))
    {
        history.record(execution);
    }
}

/// Registra la ejecución en curso, deteniendo la anterior, y hace el trabajo fuera del hilo de la interfaz.
pub(super) async fn work<T: Send + 'static>(
    handle: AppHandle,
    app: &App,
    job: impl FnOnce(&App, &Cancel) -> T + Send + 'static,
) -> Result<T, Problem> {
    let cancel = Cancel::default();
    let previous = lock(&app.run).replace(cancel.clone());
    if let Some(previous) = previous {
        previous.cancel();
    }
    tauri::async_runtime::spawn_blocking(move || job(&handle.state::<App>(), &cancel))
        .await
        .map_err(|error| problem("status.internalError", error))
}

/// `Run`: ejecuta el `main` de la solución.
#[tauri::command]
pub async fn run_solution(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
) -> Result<Execution, Problem> {
    let session = session_of(&session)?;
    work(handle, &app, move |app, cancel| {
        let tools = Tools::of(app, &session);
        let execution = engine(app).run(
            &session.code,
            MAIN_CLASS,
            RUN_TIMEOUT,
            tools.environment(),
            cancel,
        );
        if execution.status != Status::Stopped {
            let ms = |nanos: u64| Some(nanos as f64 / 1e6);
            let bytes = |value: i64| (value >= 0).then_some(value);
            record(
                app,
                &history::Execution {
                    session_id: &session.id,
                    kind: "run",
                    status: status_name(execution.status),
                    summary: Some(&execution.message),
                    compile_ms: ms(execution.compile_nanos),
                    run_ms: ms(execution.run_nanos),
                    jvm_ms: ms(execution.jvm_nanos),
                    heap_used_bytes: bytes(execution.metrics.heap_used_bytes),
                    heap_max_bytes: bytes(execution.metrics.heap_max_bytes),
                    jvm_used_bytes: bytes(execution.metrics.jvm_used_bytes),
                },
            );
        }
        execution
    })
    .await
}

fn status_name(status: Status) -> &'static str {
    match status {
        Status::Ok => "OK",
        Status::CompileError => "COMPILE_ERROR",
        Status::RuntimeError => "RUNTIME_ERROR",
        Status::Timeout => "TIMEOUT",
        Status::Stopped => "STOPPED",
        Status::InternalError => "INTERNAL_ERROR",
    }
}

#[derive(Clone, Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum TestEvent {
    Started { index: usize },
    Finished { result: CaseResult },
}

#[derive(Serialize)]
pub struct CasesReport {
    #[serde(flatten)]
    report: TestReport,
    /// Lo esperado según la referencia en los casos que no lo tenían, por índice.
    references: HashMap<usize, String>,
}

/// Los casos de `ids`, en el orden de la tabla.
fn picked(session: &Session, ids: &[String]) -> Vec<TestCase> {
    let chosen = |case: &&TestCase| ids.contains(&case.id);
    session.cases.iter().filter(chosen).cloned().collect()
}

#[tauri::command]
pub async fn run_cases(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
    ids: Vec<String>,
    on_event: Channel<TestEvent>,
) -> Result<CasesReport, Problem> {
    let session = session_of(&session)?;
    work(handle, &app, move |app, cancel| {
        let tools = Tools::of(app, &session);
        let mut cases = picked(&session, &ids);
        let references = judge::fill_from_reference(app, &session, &mut cases, cancel);
        let report = engine(app).run_all(
            &suite(&session, &session.code, &cases),
            RUN_TIMEOUT,
            tools.environment(),
            cancel,
            |progress| {
                // Si la ventana ya no escucha, no hay a quién avisar.
                let _ = on_event.send(match progress {
                    Progress::Started(index) => TestEvent::Started { index },
                    Progress::Finished(result) => TestEvent::Finished {
                        result: result.clone(),
                    },
                });
            },
        );
        if report.compiled && !cancel.is_cancelled() {
            let judged = report
                .results
                .iter()
                .filter(|r| cases[r.index].has_expected);
            let total = judged.clone().count();
            let passed = judged.filter(|r| r.status == CaseStatus::Passed).count();
            let summary = app.texts.format(
                "tests.passed",
                &[Arg::Int(passed as i64), Arg::Int(total as i64)],
            );
            record(
                app,
                &history::Execution {
                    session_id: &session.id,
                    kind: "run_all",
                    status: if passed == total { "PASSED" } else { "FAILED" },
                    summary: Some(&summary),
                    ..Default::default()
                },
            );
        }
        CasesReport { report, references }
    })
    .await
}

// ── Generador ────────────────────────────────────────────────────

/// Por qué no se puede generar con esta firma o estos límites, como clave de texto.
#[tauri::command(async)]
pub fn check_generator(
    session: &str,
    settings: Option<generator::Settings>,
) -> Option<&'static str> {
    let session = session_of(session).ok()?;
    if let Err(error) = generator::supports(session.signature.as_ref()) {
        return Some(error.text_key());
    }
    settings?.validate().err().map(generator::Error::text_key)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Generated {
    /// Los casos nuevos, como JSON de la sesión.
    cases: String,
    compiled: bool,
    compile_output: String,
    /// Cuántos quedaron sin resultado esperado porque la referencia falló.
    missing: usize,
    stopped: bool,
}

#[tauri::command]
pub async fn generate_cases(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
    settings: generator::Settings,
    reference_name: String,
    reference_code: String,
) -> Result<Generated, Problem> {
    let session = session_of(&session)?;
    let signature = session.signature.clone().ok_or_else(|| message(""))?;
    let mut cases = generator::generate(
        &settings,
        &signature,
        &reference_name,
        &reference_code,
        app.texts,
    )
    .map_err(|error| problem(error.text_key(), ""))?;
    work(handle, &app, move |app, cancel| {
        let tools = Tools::of(app, &session);
        let report = engine(app).run_all(
            &suite(&session, &reference_code, &cases),
            RUN_TIMEOUT,
            tools.environment(),
            cancel,
            |_| {},
        );
        let missing = if report.compiled {
            generator::fill_expected(&mut cases, &report)
        } else {
            cases.len()
        };
        let list: Vec<Value> = cases.iter().map(TestCase::to_json).collect();
        Generated {
            cases: json::write(&list.into()),
            compiled: report.compiled,
            compile_output: report.compile_output,
            missing,
            stopped: cancel.is_cancelled(),
        }
    })
    .await
}

// ── Comparador ───────────────────────────────────────────────────

#[derive(Deserialize)]
pub struct Candidate {
    name: String,
    code: String,
}

#[derive(Clone, Serialize)]
pub struct CompareProgress {
    name: String,
    index: usize,
    total: usize,
}

#[derive(Serialize)]
pub struct Comparison {
    rows: Vec<Row>,
    verdicts: Vec<String>,
    stopped: bool,
}

#[tauri::command]
pub async fn compare_versions(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
    candidates: Vec<Candidate>,
    on_event: Channel<CompareProgress>,
) -> Result<Comparison, Problem> {
    let session = session_of(&session)?;
    work(handle, &app, move |app, cancel| {
        let tools = Tools::of(app, &session);
        let engine = engine(app);
        // Un caso sin esperado no puede decir si una versión acierta.
        let usable = |case: &&TestCase| !case.data || case.has_expected;
        let cases: Vec<TestCase> = session.cases.iter().filter(usable).cloned().collect();
        let done = AtomicUsize::new(0);
        let mut rows = Vec::new();
        for candidate in &candidates {
            if cancel.is_cancelled() {
                break;
            }
            let _ = on_event.send(CompareProgress {
                name: candidate.name.clone(),
                index: done.fetch_add(1, Ordering::Relaxed) + 1,
                total: candidates.len(),
            });
            rows.push(engine.compare(
                &candidate.name,
                &suite(&session, &candidate.code, &cases),
                REPETITIONS,
                RUN_TIMEOUT,
                tools.environment(),
                cancel,
            ));
        }
        let verdicts = compare::verdicts(&rows, app.texts);
        Comparison {
            rows,
            verdicts,
            stopped: cancel.is_cancelled(),
        }
    })
    .await
}
