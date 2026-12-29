//! OnliCode: proyectos, árbol, archivos y ejecución. Solo se toca lo que está dentro del proyecto abierto.

use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::Duration;

use codebench_core::engine::diagnostics::{self, Diagnostic};
use codebench_core::onli_run::{Event, Outcome, Runner, Status};
use codebench_core::onli_state::PanelPrefs;
use codebench_core::outbox::Outbox;
use codebench_core::process::{Cancel, Stream};
use codebench_core::project::{self, Node, Problem};
use codebench_core::tools::SystemEnv;
use codebench_core::{notes_store, onli_state};
use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Manager, State, ipc::Channel};

use crate::state::{App, lock};

#[derive(Serialize)]
pub struct Recent {
    name: String,
    path: String,
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Prefs {
    explorer: bool,
    notes: bool,
    console: bool,
    format_bar: bool,
    show_generated: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Project {
    name: String,
    path: String,
    prefs: Prefs,
    /// El último archivo abierto de este proyecto, si sigue ahí.
    last_file: Option<String>,
    main_file: Option<String>,
}

fn text(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

/// La carpeta del proyecto abierto.
pub fn root(app: &App) -> Result<PathBuf, Problem> {
    lock(&app.project).clone().ok_or(Problem {
        key: "onlicode.projectMissing",
        arg: String::new(),
    })
}

/// Una ruta de la interfaz, si está en el proyecto. Que su destino también lo esté se comprueba al leerlo.
fn inside(app: &App, path: &str) -> Result<(PathBuf, PathBuf), Problem> {
    let root = root(app)?;
    let path = PathBuf::from(path);
    project::ensure_inside(&root, &path)?;
    Ok((root, path))
}

fn save_state(app: &App, onli: &onli_state::OnliCodeState) {
    if let Err(error) = onli.save() {
        app.log
            .error("No se pudo guardar el estado de OnliCode", error);
    }
}

#[tauri::command(async)]
pub fn recent_projects(app: State<App>) -> Vec<Recent> {
    lock(&app.onli)
        .recent_projects()
        .iter()
        .filter(|recent| Path::new(&recent.path).is_dir())
        .map(|recent| Recent {
            name: recent.name.clone(),
            path: recent.path.clone(),
        })
        .collect()
}

fn open(app: &App, folder: &Path) -> Result<Project, Problem> {
    if !folder.is_dir() {
        return Err(Problem {
            key: "onlicode.projectMissing",
            arg: text(folder),
        });
    }
    let path = text(folder);
    let name = folder
        .file_name()
        .map_or_else(|| path.clone(), |n| n.to_string_lossy().into_owned());
    let mut onli = lock(&app.onli);
    onli.add_recent_project(&name, &path);
    onli.last_project_path = Some(path.clone());
    onli.set_last_mode("onlicode");
    let prefs = *onli.panel_prefs(&path);
    // El último archivo guardado puede ser de otro proyecto.
    let last_file = onli
        .active_file
        .clone()
        .filter(|file| project::ensure_target_inside(folder, Path::new(file)).is_ok())
        .filter(|file| Path::new(file).is_file());
    save_state(app, &onli);
    *lock(&app.project) = Some(folder.to_path_buf());
    let main = folder.join("Main.java");
    Ok(Project {
        name,
        path,
        prefs: Prefs {
            explorer: prefs.explorer,
            notes: prefs.notes,
            console: prefs.console,
            format_bar: prefs.format_bar,
            show_generated: prefs.show_generated,
        },
        last_file,
        main_file: main.is_file().then(|| text(&main)),
    })
}

#[tauri::command(async)]
pub fn open_project(app: State<App>, path: &str) -> Result<Project, Problem> {
    open(&app, Path::new(path))
}

#[tauri::command(async)]
pub fn new_project(app: State<App>, name: &str) -> Result<Project, Problem> {
    let projects = app.data.workspace().join("onlicode-projects");
    let folder = project::create_project(&projects, name)?;
    open(&app, &folder)
}

#[tauri::command(async)]
pub fn check_project_name(name: &str) -> Option<Problem> {
    project::path_problem(name)
}

#[tauri::command(async)]
pub fn save_project_state(app: State<App>, prefs: Prefs, active_file: Option<String>) {
    let Ok(root) = root(&app) else {
        return;
    };
    let mut onli = lock(&app.onli);
    *onli.panel_prefs(&text(&root)) = PanelPrefs {
        explorer: prefs.explorer,
        notes: prefs.notes,
        console: prefs.console,
        format_bar: prefs.format_bar,
        show_generated: prefs.show_generated,
    };
    if let Some(file) = active_file {
        onli.active_file = Some(file);
    }
    onli.cursor_position = 0;
    save_state(&app, &onli);
}

#[tauri::command(async)]
pub fn project_tree(app: State<App>, show_generated: bool) -> Option<Node> {
    let root = root(&app).ok()?;
    root.is_dir().then(|| project::tree(&root, show_generated))
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Opened {
    /// Las notas van al panel de Notas, no al editor de código.
    is_note: bool,
    content: String,
}

#[tauri::command(async)]
pub fn open_file(app: State<App>, path: &str) -> Result<Opened, Problem> {
    let (root, file) = inside(&app, path)?;
    if notes_store::is_note(&root, &file) {
        return Ok(Opened {
            is_note: true,
            content: String::new(),
        });
    }
    Ok(Opened {
        is_note: false,
        content: project::read_text(&root, &file)?,
    })
}

#[tauri::command(async)]
pub fn save_file(app: State<App>, path: &str, content: &str) -> Result<(), Problem> {
    let (root, file) = inside(&app, path)?;
    project::write_text(&root, &file, content).inspect_err(|_| {
        app.log.error("No se pudo guardar", file.display());
    })
}

/// Por qué no se puede crear `name` en `folder`, para decirlo mientras se escribe.
#[tauri::command(async)]
pub fn check_new_entry(folder: &str, name: &str) -> Option<Problem> {
    project::path_problem(name).or_else(|| {
        Path::new(folder).join(name).exists().then(|| Problem {
            key: "name.exists",
            arg: String::new(),
        })
    })
}

#[tauri::command(async)]
pub fn check_rename(path: &str, name: &str) -> Option<Problem> {
    let path = Path::new(path);
    let old = path.file_name().map(|n| n.to_string_lossy().to_lowercase());
    project::name_problem(name).or_else(|| {
        // Cambiar solo mayúsculas es válido aunque Windows diga que el archivo ya existe.
        let taken = old != Some(name.to_lowercase()) && path.with_file_name(name).exists();
        taken.then(|| Problem {
            key: "name.exists",
            arg: String::new(),
        })
    })
}

#[tauri::command(async)]
pub fn create_entry(
    app: State<App>,
    folder: &str,
    name: &str,
    dir: bool,
) -> Result<String, Problem> {
    let root = root(&app)?;
    let folder = Path::new(folder);
    let created = if dir {
        project::create_folder(&root, folder, name)?
    } else {
        project::create_file(&root, folder, name)?
    };
    Ok(text(&created))
}

#[tauri::command(async)]
pub fn rename_entry(app: State<App>, path: &str, name: &str) -> Result<String, Problem> {
    let root = root(&app)?;
    project::rename(&root, Path::new(path), name).map(|renamed| text(&renamed))
}

#[tauri::command(async)]
pub fn delete_entry(app: State<App>, path: &str) -> Result<(), Problem> {
    let root = root(&app)?;
    project::delete(&root, Path::new(path))
}

/// Archivos que el árbol no muestra y que se borrarían con la carpeta.
#[tauri::command(async)]
pub fn hidden_files(app: State<App>, path: &str) -> usize {
    match inside(&app, path) {
        Ok((_, folder)) if folder.is_dir() => project::hidden_files_in(&folder),
        _ => 0,
    }
}

/// El archivo al que apunta una referencia de la consola, si está en el proyecto.
#[tauri::command(async)]
pub fn find_source(app: State<App>, name: &str, near: Option<String>) -> Option<String> {
    let root = root(&app).ok()?;
    let folder = near
        .as_deref()
        .and_then(|file| Path::new(file).parent())
        .unwrap_or(&root);
    let target = folder.join(name);
    (project::ensure_target_inside(&root, &target).is_ok() && target.is_file())
        .then(|| text(&target))
}

#[derive(Clone, Serialize)]
#[serde(tag = "kind", rename_all = "lowercase")]
pub enum RunEvent {
    Compiling,
    Running,
    Stdout { text: String },
    Stderr { text: String },
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RunResult {
    #[serde(flatten)]
    outcome: Outcome,
    diagnostics: Vec<Diagnostic>,
}

/// Envía a la interfaz la salida acumulada.
fn flush(outbox: &Outbox, channel: &Channel<RunEvent>) {
    for (stream, text) in outbox.take() {
        let event = match stream {
            Stream::Stdout => RunEvent::Stdout { text },
            Stream::Stderr => RunEvent::Stderr { text },
        };
        // Si la ventana ya no escucha, no hay a quién avisar.
        let _ = channel.send(event);
    }
}

fn execute(app: &App, file: &Path, cancel: &Cancel, channel: &Channel<RunEvent>) -> RunResult {
    let outbox = Outbox::default();
    let done = AtomicBool::new(false);
    let runner = Runner::new(SystemEnv::current(), app.texts, app.log.clone());
    let outcome = thread::scope(|scope| {
        scope.spawn(|| {
            while !done.load(Ordering::Acquire) {
                thread::sleep(Duration::from_millis(40));
                flush(&outbox, channel);
            }
        });
        let outcome = runner.run(file, cancel, |event| match event {
            Event::Compiling => {
                let _ = channel.send(RunEvent::Compiling);
            }
            Event::Running => {
                let _ = channel.send(RunEvent::Running);
            }
            Event::Output(stream, text) => outbox.push(stream, text),
        });
        done.store(true, Ordering::Release);
        outcome
    });
    flush(&outbox, channel);
    let diagnostics = if outcome.status == Status::CompileError {
        let name = file.file_name().unwrap_or_default().to_string_lossy();
        diagnostics::errors_for(&outcome.message, &name)
    } else {
        Vec::new()
    };
    RunResult {
        outcome,
        diagnostics,
    }
}

#[tauri::command]
pub async fn run_file(
    handle: AppHandle,
    app: State<'_, App>,
    path: String,
    on_event: Channel<RunEvent>,
) -> Result<RunResult, Problem> {
    let (root, file) = inside(&app, &path)?;
    project::ensure_target_inside(&root, &file)?;
    let cancel = Cancel::default();
    let previous = lock(&app.run).replace(cancel.clone());
    if let Some(previous) = previous {
        previous.cancel();
    }
    tauri::async_runtime::spawn_blocking(move || {
        execute(&handle.state::<App>(), &file, &cancel, &on_event)
    })
    .await
    .map_err(|error| Problem {
        key: "status.internalError",
        arg: error.to_string(),
    })
}

#[tauri::command(async)]
pub fn stop_run(app: State<App>) {
    if let Some(cancel) = lock(&app.run).as_ref() {
        cancel.cancel();
    }
}
