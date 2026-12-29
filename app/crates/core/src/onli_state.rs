//! Estado de OnliCode (`workspace/onlicode-state.json`): último modo y proyecto, recientes y paneles por proyecto.

use std::env;
use std::io;
use std::path::{Component, Path, PathBuf};

use serde::{Deserialize, Serialize};

use crate::files::{read_text, write_data};
use crate::json::{self, Object, Value};
use crate::log::Log;

const MAX_RECENT: usize = 10;
/// Proyectos de los que se recuerdan los paneles: los últimos usados.
const MAX_PROJECT_PANELS: usize = 50;

#[derive(Clone, Debug, PartialEq)]
pub struct RecentProject {
    pub name: String,
    pub path: String,
}

/// Qué se ve en un proyecto. Al abrirlo por primera vez, solo el Explorador y el Editor.
#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelPrefs {
    pub explorer: bool,
    pub notes: bool,
    pub console: bool,
    /// Barra de formato de Notas.
    pub format_bar: bool,
    /// Si el Explorador muestra `.class`, `.pyc` y `__pycache__`.
    pub show_generated: bool,
}

impl Default for PanelPrefs {
    fn default() -> Self {
        Self {
            explorer: true,
            notes: false,
            console: false,
            format_bar: false,
            show_generated: false,
        }
    }
}

#[derive(Clone, Debug)]
pub struct OnliCodeState {
    file: PathBuf,
    log: Log,
    /// `leet` u `onlicode`; un valor desconocido leído del archivo se conserva.
    pub last_mode: String,
    pub last_project_path: Option<String>,
    pub active_file: Option<String>,
    /// Posición en unidades UTF-16, como la guarda Java.
    pub cursor_position: i32,
    pub notes_light: bool,
    pub notes_editor_font: Option<String>,
    pub notes_view_font: Option<String>,
    recent_projects: Vec<RecentProject>,
    /// Del proyecto usado hace más tiempo al más reciente.
    project_panels: Vec<(String, PanelPrefs)>,
}

impl OnliCodeState {
    /// Sin archivo, o con uno no válido, el estado inicial.
    pub fn load(workspace: &Path, log: Log) -> Self {
        let mut state = Self {
            file: workspace.join("onlicode-state.json"),
            log,
            last_mode: "leet".into(),
            last_project_path: None,
            active_file: None,
            cursor_position: 0,
            notes_light: false,
            notes_editor_font: None,
            notes_view_font: None,
            recent_projects: Vec::new(),
            project_panels: Vec::new(),
        };
        if !state.file.is_file() {
            return state;
        }
        let result = read_text(&state.file)
            .map_err(|e| e.to_string())
            .and_then(|text| json::parse(&text).map_err(|e| e.to_string()))
            .and_then(|value| {
                let map = value.as_object().ok_or("no es un objeto")?;
                state.apply(map)
            });
        if let Err(error) = result {
            state
                .log
                .error("Estado de OnliCode no válido; se ignora", error);
        }
        state
    }

    /// # Errors
    /// Si no se puede escribir en la carpeta de datos. También se registra.
    pub fn save(&self) -> io::Result<()> {
        let result = write_data(&self.file, &json::write(&self.to_json()));
        if let Err(error) = &result {
            self.log
                .error("No se pudo guardar el estado de OnliCode", error);
        }
        result
    }

    pub fn set_last_mode(&mut self, mode: &str) {
        self.last_mode = if mode == "onlicode" { mode } else { "leet" }.into();
    }

    pub fn recent_projects(&self) -> &[RecentProject] {
        &self.recent_projects
    }

    /// Pone el proyecto el primero. Si ya estaba, aunque su ruta se escribiera de otra forma, no se repite.
    pub fn add_recent_project(&mut self, name: &str, path: &str) {
        let key = project_key(path);
        self.recent_projects
            .retain(|recent| project_key(&recent.path) != key);
        self.recent_projects.insert(
            0,
            RecentProject {
                name: name.into(),
                path: path.into(),
            },
        );
        self.recent_projects.truncate(MAX_RECENT);
    }

    /// Paneles del proyecto, que pasa a ser el más reciente. Si no tenía, se crean con los valores iniciales.
    pub fn panel_prefs(&mut self, project_path: &str) -> &mut PanelPrefs {
        let key = project_key(project_path);
        let prefs = match self.project_panels.iter().position(|(k, _)| *k == key) {
            Some(index) => self.project_panels.remove(index).1,
            None => PanelPrefs::default(),
        };
        if self.project_panels.len() >= MAX_PROJECT_PANELS {
            let excess = self.project_panels.len() + 1 - MAX_PROJECT_PANELS;
            self.project_panels.drain(..excess);
        }
        self.project_panels.push((key, prefs));
        let last = self.project_panels.len() - 1;
        &mut self.project_panels[last].1
    }

    /// Lee campo a campo. Un tipo inesperado en `activeFile` corta la lectura; en `lastProjectPath` y en los recientes
    /// solo se omite ese dato y se registra (DOM-02). La paridad con la app Java en este caso no está verificada.
    fn apply(&mut self, map: &Object) -> Result<(), String> {
        let text = |map: &Object, key: &str| match map.get(key) {
            Some(value) => value
                .as_str()
                .map(|s| Some(s.to_owned()))
                .ok_or_else(|| key.to_owned()),
            None => Ok(None),
        };
        let flag = |map: &Object, key: &str| map.get(key) == Some(&Value::Bool(true));
        let font = |key: &str| map.get(key).and_then(Value::as_str).map(str::to_owned);

        if let Some(mode) = map.raw("lastMode") {
            // `String.valueOf`: un null del archivo queda como el texto "null".
            self.last_mode = match mode {
                Value::String(mode) => mode.clone(),
                other => json::write(other).trim_end().to_owned(),
            };
        }
        self.last_project_path = text(map, "lastProjectPath").unwrap_or_else(|bad| {
            self.log
                .error("Campo de OnliCode no válido; se ignora", bad);
            None
        });
        self.active_file = text(map, "activeFile")?;
        self.cursor_position = map
            .get("cursorPosition")
            .and_then(Value::int_value)
            .unwrap_or(0);
        self.notes_light = flag(map, "notesLight");
        self.notes_editor_font = font("notesEditorFont");
        self.notes_view_font = font("notesViewFont");
        if let Some(panels) = map.get("projectPanels").and_then(Value::as_object) {
            for (key, value) in panels.iter() {
                let Some(value) = value.as_object() else {
                    continue;
                };
                self.project_panels.push((
                    key.to_owned(),
                    PanelPrefs {
                        explorer: value.get("explorer") != Some(&Value::Bool(false)),
                        notes: flag(value, "notes"),
                        console: flag(value, "console"),
                        format_bar: flag(value, "formatBar"),
                        show_generated: flag(value, "showGenerated"),
                    },
                ));
            }
        }
        if let Some(recent) = map.get("recentProjects").and_then(Value::as_array) {
            for entry in recent.iter().filter_map(Value::as_object) {
                // Un campo mal escrito deja fuera solo esa carpeta: el resto de recientes se conserva.
                let field = |key: &str| {
                    text(entry, key).unwrap_or_else(|bad| {
                        self.log
                            .error("Proyecto reciente con un campo no válido; se omite", bad);
                        None
                    })
                };
                if let (Some(name), Some(path)) = (field("name"), field("path")) {
                    // Están del más reciente al más antiguo: de los repetidos vale el primero.
                    let key = project_key(&path);
                    let mut known = self.recent_projects.iter();
                    if known.all(|recent| project_key(&recent.path) != key) {
                        self.recent_projects.push(RecentProject { name, path });
                    }
                }
            }
        }
        Ok(())
    }

    fn to_json(&self) -> Value {
        let mut map = Object::new();
        map.insert("lastMode", &self.last_mode);
        map.insert("lastProjectPath", self.last_project_path.as_ref());
        map.insert("activeFile", self.active_file.as_ref());
        map.insert("cursorPosition", self.cursor_position);
        map.insert("notesLight", self.notes_light);
        map.insert("notesEditorFont", self.notes_editor_font.as_ref());
        map.insert("notesViewFont", self.notes_view_font.as_ref());
        let recent = self.recent_projects.iter().map(|recent| {
            let mut entry = Object::new();
            entry.insert("name", &recent.name);
            entry.insert("path", &recent.path);
            Value::from(entry)
        });
        map.insert("recentProjects", recent.collect::<Vec<_>>());
        let mut panels = Object::new();
        for (key, prefs) in &self.project_panels {
            let mut value = Object::new();
            value.insert("explorer", prefs.explorer);
            value.insert("notes", prefs.notes);
            value.insert("console", prefs.console);
            value.insert("formatBar", prefs.format_bar);
            value.insert("showGenerated", prefs.show_generated);
            panels.insert(key.as_str(), value);
        }
        map.insert("projectPanels", panels);
        map.into()
    }
}

/// Clave de un proyecto: su ruta absoluta sin `.` ni `..` y en minúsculas, como `Path.normalize` de Java. No mira el
/// disco, pero una ruta relativa se completa con la carpeta actual del proceso.
///
/// No se usa `std::path::absolute`: Windows quitaría los puntos y espacios finales de cada carpeta.
pub fn project_key(project_path: &str) -> String {
    let unified = project_path.replace('/', "\\");
    let mut path = PathBuf::from(&unified);
    if !path.is_absolute()
        && let Ok(current) = env::current_dir()
    {
        path = current.join(path);
    }
    let mut normalized = PathBuf::new();
    for component in path.components() {
        match component {
            Component::CurDir => {}
            Component::ParentDir => {
                if matches!(
                    normalized.components().next_back(),
                    Some(Component::Normal(_))
                ) {
                    normalized.pop();
                }
            }
            other => normalized.push(other),
        }
    }
    normalized.to_string_lossy().to_lowercase()
}
