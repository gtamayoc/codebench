//! Panel de Notas: `notes.md` y `notes/*.md` del proyecto abierto.

use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

use codebench_core::project::{self, Problem};
use codebench_core::{browser, markdown, notes_store};
use serde::{Deserialize, Serialize};
use tauri::State;

use crate::commands::onli::root;
use crate::state::{App, lock};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Note {
    path: String,
    name: String,
    /// La principal: no se puede cerrar y puede no existir todavía.
    root: bool,
    content: String,
    /// Por qué no se pudo leer. Una nota ilegible no se edita ni se sobrescribe.
    error: Option<Problem>,
    /// Cuándo se escribió, en milisegundos desde 1970.
    saved_at: Option<u64>,
}

fn saved_at(file: &Path) -> Option<u64> {
    let modified = file.metadata().and_then(|m| m.modified()).ok()?;
    let since = modified.duration_since(UNIX_EPOCH).ok()?;
    u64::try_from(since.as_millis()).ok()
}

fn read(app: &App, project: &Path, file: &Path) -> Note {
    let is_root = file == notes_store::root_file(project);
    let (content, error) = if file.exists() {
        match project::read_text(file) {
            Ok(content) => (content, None),
            Err(error) => {
                app.log.error("No se pudo leer una nota", file.display());
                (String::new(), Some(error))
            }
        }
    } else {
        (String::new(), None)
    };
    Note {
        path: file.to_string_lossy().into_owned(),
        name: file
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned(),
        root: is_root,
        content,
        error,
        saved_at: saved_at(file),
    }
}

/// Una ruta que es (o puede ser) una nota del proyecto.
fn note_path(app: &App, path: &str) -> Result<(PathBuf, PathBuf), Problem> {
    let project = root(app)?;
    let file = PathBuf::from(path);
    project::ensure_inside(&project, &file)?;
    let markdown = path.to_lowercase().ends_with(".md");
    let in_place = file == notes_store::root_file(&project)
        || file.parent() == Some(&notes_store::folder(&project));
    if markdown && in_place {
        Ok((project, file))
    } else {
        Err(Problem {
            key: "onlicode.openFailed",
            arg: path.to_owned(),
        })
    }
}

/// La principal primero y después las de `notes/`. Leer no crea nada.
#[tauri::command(async)]
pub fn list_notes(app: State<App>) -> Result<Vec<Note>, Problem> {
    let project = root(&app)?;
    let extra = notes_store::extra_files(&project).map_err(|error| {
        app.log
            .error("No se pudo listar la carpeta de notas", error);
        Problem {
            key: "onlicode.loadFailed",
            arg: "notes/".to_owned(),
        }
    })?;
    let mut notes = vec![read(&app, &project, &notes_store::root_file(&project))];
    notes.extend(extra.iter().map(|file| read(&app, &project, file)));
    Ok(notes)
}

#[tauri::command(async)]
pub fn read_note(app: State<App>, path: &str) -> Result<Note, Problem> {
    let (project, file) = note_path(&app, path)?;
    Ok(read(&app, &project, &file))
}

#[tauri::command(async)]
pub fn save_note(app: State<App>, path: &str, content: &str) -> Result<Option<u64>, Problem> {
    let (project, file) = note_path(&app, path)?;
    project::write_text(&project, &file, content).inspect_err(|_| {
        app.log.error("No se pudo guardar una nota", file.display());
    })?;
    Ok(saved_at(&file))
}

/// Crea `notes/<base>.md` sin pisar ninguna y devuelve su ruta.
#[tauri::command(async)]
pub fn create_note(app: State<App>, base: &str, content: &str) -> Result<String, Problem> {
    let project = root(&app)?;
    let failed = || Problem {
        key: "onlicode.noteCreateFailed",
        arg: format!("notes/{base}.md"),
    };
    if project::name_problem(base).is_some() {
        return Err(failed());
    }
    project::ensure_inside(&project, &project.join("notes").join(base))?;
    let file = notes_store::create(&project, base, content).map_err(|error| {
        app.log.error("No se pudo crear una nota", error);
        failed()
    })?;
    Ok(file.to_string_lossy().into_owned())
}

#[tauri::command(async)]
pub fn render_markdown(source: &str) -> String {
    markdown::to_html(source)
}

/// Posición (UTF-16) de la letra de la casilla de una línea.
#[tauri::command(async)]
pub fn task_box(source: &str, line: usize) -> Option<usize> {
    markdown::task_box_offset(source, line)
}

#[tauri::command(async)]
pub fn open_url(app: State<App>, url: &str) -> Result<(), Problem> {
    browser::open(url).map_err(|error| {
        app.log.error("No se pudo abrir un enlace", error);
        Problem {
            key: "onlicode.linkFailed",
            arg: String::new(),
        }
    })
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NotesLook {
    light: bool,
    editor_font: Option<String>,
    view_font: Option<String>,
}

#[tauri::command(async)]
pub fn notes_look(app: State<App>) -> NotesLook {
    let onli = lock(&app.onli);
    NotesLook {
        light: onli.notes_light,
        editor_font: onli.notes_editor_font.clone(),
        view_font: onli.notes_view_font.clone(),
    }
}

#[tauri::command(async)]
pub fn set_notes_look(app: State<App>, look: NotesLook) {
    let mut onli = lock(&app.onli);
    onli.notes_light = look.light;
    onli.notes_editor_font = look.editor_font;
    onli.notes_view_font = look.view_font;
    if let Err(error) = onli.save() {
        app.log
            .error("No se pudo guardar el aspecto de las notas", error);
    }
}
