//! Casos juez: prepararlos, enviar la solución y consultar los envíos.

use std::collections::HashMap;
use std::hash::{DefaultHasher, Hash, Hasher};
use std::io;
use std::ops::ControlFlow;
use std::sync::Mutex;

use codebench_core::engine::build::{BuildError, REFERENCE_LIMIT, Request};
use codebench_core::engine::submit::{Submission, Verdict};
use codebench_core::history;
use codebench_core::i18n::Arg;
use codebench_core::json;
use codebench_core::judge::{Judge, JudgeStore, MAX_TIME_LIMIT_MS, MIN_TIME_LIMIT_MS, Reference};
use codebench_core::limits::{self, Limits};
use codebench_core::problem::TestCase;
use codebench_core::process::Cancel;
use codebench_core::project::Problem;
use codebench_core::session::{Session, now_ms};
use codebench_core::submissions::{Entry, SubmissionStore};
use serde::Serialize;
use tauri::ipc::Channel;
use tauri::{AppHandle, State};

use super::common::{MAIN_CLASS, Tools, engine, message, problem, record, session_of, work};
use crate::state::{App, lock};

/// Respuestas de la referencia que se recuerdan mientras la app está abierta.
const MAX_ANSWERS: usize = 1_000;

pub fn judges(app: &App) -> JudgeStore {
    JudgeStore::new(&app.data.workspace(), app.log.clone())
}

pub fn submissions(app: &App) -> SubmissionStore {
    SubmissionStore::new(&app.data.workspace(), app.log.clone())
}

// ── Preparar ─────────────────────────────────────────────────────

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct JudgeInfo {
    cases: usize,
    timing_only: usize,
    time_limit_ms: u64,
    seed: i64,
    reference: Option<Reference>,
    outdated: bool,
}

impl JudgeInfo {
    fn of(judge: &Judge, session: &Session) -> Self {
        Self {
            cases: judge.cases.len(),
            timing_only: judge.timing_only(),
            time_limit_ms: judge.time_limit_ms,
            seed: judge.seed,
            outdated: judge.is_outdated(session.signature.as_ref(), &session.constraints),
            reference: judge.reference.clone(),
        }
    }
}

/// Lo que hay preparado para una sesión, o lo que trae su ficha si aún no se ha guardado.
#[tauri::command(async)]
pub fn judge_info(app: State<App>, session: &str) -> Result<Option<JudgeInfo>, Problem> {
    let session = session_of(session)?;
    if let Some(judge) = judges(&app).load(&session.id) {
        return Ok(Some(JudgeInfo::of(&judge, &session)));
    }
    let arrived = lock(&app.arrived_judges);
    let judge = arrived.get(&session.id);
    Ok(judge.map(|judge| JudgeInfo::of(judge, &session)))
}

/// Los límites con los que empezar: los del juez si sigue vigente, o los que se leen de las restricciones.
#[tauri::command(async)]
pub fn judge_limits(app: State<App>, session: &str) -> Result<Vec<Limits>, Problem> {
    let session = session_of(session)?;
    let signature = session
        .signature
        .as_ref()
        .ok_or_else(|| problem("judge.noSignature", ""))?;
    let saved = judges(&app)
        .load(&session.id)
        .filter(|judge| !judge.is_outdated(Some(signature), &session.constraints))
        .map(|judge| judge.limits)
        .filter(|limits| limits::validate(limits, signature).is_ok());
    Ok(saved.unwrap_or_else(|| limits::detect(signature, &session.constraints)))
}

/// Cambia solo el límite de tiempo: los casos siguen sirviendo.
#[tauri::command(async)]
pub fn set_time_limit(app: State<App>, id: &str, time_limit_ms: u64) -> Result<(), Problem> {
    if !(MIN_TIME_LIMIT_MS..=MAX_TIME_LIMIT_MS).contains(&time_limit_ms) {
        return Err(problem("judge.error.time", ""));
    }
    let store = judges(&app);
    let mut judge = store.load(id).ok_or_else(|| problem("judge.missing", ""))?;
    judge.time_limit_ms = time_limit_ms;
    store
        .save(id, &judge)
        .map_err(|_| problem("status.saveFailed", ""))
}

#[derive(Clone, Serialize)]
pub struct BuildProgress {
    done: usize,
    total: usize,
}

#[derive(Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum BuildReply {
    #[serde(rename_all = "camelCase")]
    Built {
        cases: usize,
        timing_only: usize,
        requested: usize,
        discarded: usize,
        reduced: bool,
        /// Pocos casos comprueban la respuesta: no se ha guardado, hay que preguntar (`keep_judge`).
        low_coverage: bool,
    },
    Failed {
        message: String,
        detail: String,
    },
    Stopped,
}

#[expect(
    clippy::too_many_arguments,
    reason = "build_judge es un comando de Tauri: cada parámetro es un argumento IPC con nombre propio en la interfaz"
)]
#[tauri::command]
pub async fn build_judge(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
    limits: Vec<Limits>,
    count: usize,
    seed: i64,
    time_limit_ms: u64,
    reference: Reference,
    on_event: Channel<BuildProgress>,
) -> Result<BuildReply, Problem> {
    let session = session_of(&session)?;
    work(handle, &app, move |app, cancel| {
        let Some(signature) = &session.signature else {
            return Err(problem("judge.noSignature", ""));
        };
        let tools = Tools::in_language(app, &session, reference.language);
        let request = Request {
            class_name: MAIN_CLASS,
            method: session.method.trim(),
            signature,
            constraints: &session.constraints,
            limits,
            count,
            seed,
            time_limit_ms,
            reference,
            reference_limit: REFERENCE_LIMIT,
            own_cases: &session.cases,
            own_language: session.language,
        };
        let built =
            engine(app).build_judge(&request, tools.environment(), cancel, |done, total| {
                // Si la ventana ya no escucha, no hay a quién avisar.
                let _ = on_event.send(BuildProgress { done, total });
            });
        let built = match built {
            Ok(_) if cancel.is_cancelled() => return Ok(BuildReply::Stopped),
            Ok(built) => built,
            Err(error) => return Ok(failure(app, error)),
        };
        let low_coverage = built.low_coverage();
        let reply = BuildReply::Built {
            cases: built.judge.cases.len(),
            timing_only: built.judge.timing_only(),
            requested: built.requested,
            discarded: built.discarded,
            reduced: built.reduced,
            low_coverage,
        };
        if low_coverage {
            *lock(&app.unsaved_judge) = Some((session.id.clone(), built.judge));
        } else {
            judges(app)
                .save(&session.id, &built.judge)
                .map_err(|_| problem("status.saveFailed", ""))?;
        }
        Ok(reply)
    })
    .await?
}

fn failure(app: &App, error: BuildError) -> BuildReply {
    let texts = app.texts;
    let (message, detail) = match error {
        BuildError::Cancelled => return BuildReply::Stopped,
        BuildError::Limits(invalid) => {
            let text = texts.get(invalid.reason.text_key());
            let message = if invalid.name.is_empty() {
                text.to_owned()
            } else {
                format!("{}: {text}", invalid.name)
            };
            (message, String::new())
        }
        BuildError::Compile { output, .. } => (texts.get("gen.refNoCompile").to_owned(), output),
        BuildError::OwnCase {
            name,
            expected,
            actual,
        } => (
            texts.format("judge.ownCase", &[Arg::Text(&name)]),
            texts.format(
                "judge.ownCaseDetail",
                &[Arg::Text(&expected), Arg::Text(&actual)],
            ),
        ),
        BuildError::Crash { input, message } => (
            texts.get("judge.crash").to_owned(),
            format!("{message}\n\n{input}"),
        ),
        BuildError::Rejected => (texts.get("judge.rejected").to_owned(), String::new()),
        BuildError::Internal(error) => (engine(app).explain(&error), String::new()),
    };
    BuildReply::Failed { message, detail }
}

/// Decide sobre el juez que quedó sin guardar por comprobar pocas respuestas.
#[tauri::command(async)]
pub fn keep_judge(app: State<App>, id: &str, keep: bool) -> Result<(), Problem> {
    settle(&app.unsaved_judge, id, keep, |judge| {
        judges(&app).save(id, judge)
    })
    .map_err(|_| problem("status.saveFailed", ""))
}

/// Guarda o descarta el juez pendiente si es de la sesión `id`. El de otra sigue esperando su respuesta, y también uno que
/// no se pudo guardar.
fn settle(
    unsaved: &Mutex<Option<(String, Judge)>>,
    id: &str,
    keep: bool,
    save: impl FnOnce(&Judge) -> io::Result<()>,
) -> io::Result<()> {
    let own = lock(unsaved).take_if(|(owner, _)| owner == id);
    let Some((owner, judge)) = own.filter(|_| keep) else {
        return Ok(());
    };
    save(&judge).inspect_err(|_| {
        lock(unsaved).get_or_insert((owner, judge));
    })
}

// ── Enviar ───────────────────────────────────────────────────────

#[derive(Clone, Serialize)]
pub struct SubmitProgress {
    done: usize,
    total: usize,
}

#[tauri::command]
pub async fn submit_solution(
    handle: AppHandle,
    app: State<'_, App>,
    session: String,
    on_event: Channel<SubmitProgress>,
) -> Result<Submission, Problem> {
    let session = session_of(&session)?;
    work(handle, &app, move |app, cancel| {
        let judge = judges(app)
            .load(&session.id)
            .filter(|judge| !judge.cases.is_empty())
            .ok_or_else(|| problem("judge.missing", ""))?;
        let signature = session
            .signature
            .as_ref()
            .filter(|signature| !judge.is_outdated(Some(signature), &session.constraints))
            .ok_or_else(|| problem("judge.outdated", ""))?;
        let tools = Tools::of(app, &session);
        let total = judge.cases.len();
        let result = engine(app).submit(
            &session.code,
            MAIN_CLASS,
            session.method.trim(),
            signature,
            &judge,
            tools.environment(),
            cancel,
            |done| {
                let _ = on_event.send(SubmitProgress { done, total });
            },
        );
        if !matches!(result.verdict, Verdict::Stopped | Verdict::InternalError) {
            keep(app, &session, &result);
        }
        Ok(result)
    })
    .await?
}

/// Anota el envío. Si no se puede escribir queda en el registro: el veredicto se enseña igual.
fn keep(app: &App, session: &Session, result: &Submission) {
    let entry = Entry {
        at: now_ms(),
        language: session.language,
        verdict: result.verdict,
        passed: result.passed,
        total: result.total,
        slowest_nanos: result.slowest_nanos,
        heap_used_bytes: result.heap_used_bytes,
        code: session.code.clone(),
    };
    let _ = submissions(app).add(&session.id, entry);
    let counts = [
        Arg::Int(result.passed as i64),
        Arg::Int(result.total as i64),
    ];
    let ms = |nanos: u64| Some(nanos as f64 / 1e6);
    record(
        app,
        &history::Execution {
            session_id: &session.id,
            kind: "submit",
            status: result.verdict.name(),
            summary: Some(&app.texts.format("submit.passed", &counts)),
            compile_ms: ms(result.compile_nanos),
            run_ms: ms(result.total_nanos),
            heap_used_bytes: (result.heap_used_bytes >= 0).then_some(result.heap_used_bytes),
            ..Default::default()
        },
    );
}

#[tauri::command(async)]
pub fn list_submissions(app: State<App>, id: &str) -> Vec<Entry> {
    submissions(&app).list(id)
}

// ── Casos propios sin esperado ───────────────────────────────────

/// Completa los casos tipados sin esperado con la respuesta de la referencia, si la hay. Devuelve cuáles, por índice.
/// Un fallo de la referencia no impide ejecutar: esos casos siguen sin esperado.
pub fn fill_from_reference(
    app: &App,
    session: &Session,
    cases: &mut [TestCase],
    cancel: &Cancel,
) -> HashMap<usize, String> {
    let mut found = HashMap::new();
    let missing: Vec<usize> = (0..cases.len())
        .filter(|&i| cases[i].data && !cases[i].has_expected)
        .collect();
    let Some(signature) = session.signature.as_ref().filter(|_| !missing.is_empty()) else {
        return found;
    };
    let Some(reference) = judges(app).load(&session.id).and_then(|j| j.reference) else {
        return found;
    };
    let key = |input: &str| {
        let mut hasher = DefaultHasher::new();
        let signature = json::write(&signature.to_json());
        (reference.language, &reference.code, &session.method).hash(&mut hasher);
        (signature, input).hash(&mut hasher);
        hasher.finish()
    };
    let mut asked = Vec::new();
    for i in missing {
        match lock(&app.answers).get(&key(&cases[i].input)) {
            Some(answer) => {
                found.insert(i, answer.clone());
            }
            None => asked.push(i),
        }
    }
    if !asked.is_empty() {
        let inputs: Vec<&str> = asked.iter().map(|&i| cases[i].input.as_str()).collect();
        let tools = Tools::in_language(app, session, reference.language);
        let engine = engine(app);
        let program = engine.program(
            &reference.code,
            MAIN_CLASS,
            session.method.trim(),
            signature,
            tools.environment(),
            cancel,
        );
        let ran = program.and_then(|mut program| {
            program.run(&inputs, REFERENCE_LIMIT, true, cancel, |call| {
                if let Some(actual) = &call.actual {
                    let answer = json::write_line(actual);
                    let mut answers = lock(&app.answers);
                    if answers.len() >= MAX_ANSWERS {
                        answers.clear();
                    }
                    answers.insert(key(inputs[call.index]), answer.clone());
                    found.insert(asked[call.index], answer);
                }
                ControlFlow::Continue(())
            })
        });
        if let Err(error) = ran {
            app.log.error("La referencia no pudo responder", error);
        }
    }
    for (&i, answer) in &found {
        cases[i].expected = answer.clone();
        cases[i].has_expected = true;
    }
    found
}

/// Guarda los casos juez que llegaron con la ficha de una sesión, si los había. Si falla se conservan para el
/// siguiente intento.
pub fn keep_arrived(app: &App, id: &str) -> Result<(), Problem> {
    // Sin el bloqueo mientras se escribe: un juez puede ocupar decenas de megas.
    let Some(judge) = lock(&app.arrived_judges).remove(id) else {
        return Ok(());
    };
    judges(app).save(id, &judge).map_err(|_| {
        lock(&app.arrived_judges).insert(id.to_owned(), judge);
        problem("status.saveFailed", "")
    })
}

/// Borra lo que cuelga de una sesión.
pub fn delete_all(app: &App, id: &str) -> Result<(), Problem> {
    judges(app)
        .delete(id)
        .and_then(|()| submissions(app).delete(id))
        .map_err(|error| message(error.to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn pending() -> Mutex<Option<(String, Judge)>> {
        let texts = codebench_core::i18n::Texts::new("es");
        let (_, judge) = codebench_core::sample::ready("x", texts);
        Mutex::new(Some(("A".to_owned(), judge)))
    }

    fn waiting(unsaved: &Mutex<Option<(String, Judge)>>) -> bool {
        lock(unsaved).is_some()
    }

    #[test]
    fn responder_por_otra_sesion_no_descarta_el_juez_pendiente() {
        for keep in [true, false] {
            let unsaved = pending();
            let settled = settle(&unsaved, "B", keep, |_| panic!("no es de esta sesión"));
            assert!(settled.is_ok() && waiting(&unsaved), "{keep}");
        }
    }

    #[test]
    fn el_juez_pendiente_se_guarda_o_se_descarta_una_vez() {
        let unsaved = pending();
        let mut saved = 0;
        for _ in 0..2 {
            let settled = settle(&unsaved, "A", true, |_| {
                saved += 1;
                Ok(())
            });
            assert!(settled.is_ok());
        }
        assert_eq!((saved, waiting(&unsaved)), (1, false));

        let unsaved = pending();
        assert!(settle(&unsaved, "A", false, |_| panic!("no se guarda")).is_ok());
        assert!(!waiting(&unsaved));
    }

    #[test]
    fn un_juez_que_no_se_pudo_guardar_sigue_pendiente() {
        let unsaved = pending();
        assert!(settle(&unsaved, "A", true, |_| Err(io::Error::other("lleno"))).is_err());
        assert!(waiting(&unsaved));
    }
}
