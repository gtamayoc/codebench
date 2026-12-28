//! Sesiones de Leet y estado de la última sesión en la carpeta `workspace/`.

use std::cmp::Reverse;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};

use crate::files::{data_file, read_text, remove_if_exists, write_data};
use crate::json::{self, Object, Value};
use crate::log::Log;
use crate::session::Session;

/// Si la app se cerró bien y qué sesión estaba abierta (`state.json`).
#[derive(Clone, Debug, PartialEq)]
pub struct State {
    /// `false` mientras hay una sesión abierta. Si sigue así al arrancar, la app no se cerró bien.
    pub clean_exit: bool,
    pub last_session_id: Option<String>,
}

pub struct SessionStore {
    sessions: PathBuf,
    state: PathBuf,
    log: Log,
}

impl SessionStore {
    pub fn new(workspace: &Path, log: Log) -> Self {
        Self {
            sessions: workspace.join("sessions"),
            state: workspace.join("state.json"),
            log,
        }
    }

    /// De la más reciente a la más antigua. Las que [`load`](Self::load) no abriría se omiten y se registran.
    pub fn list(&self) -> Vec<Session> {
        let entries = match fs::read_dir(&self.sessions) {
            Ok(entries) => entries,
            Err(error) => {
                if error.kind() != io::ErrorKind::NotFound {
                    self.log.error("No se pudo listar las sesiones", error);
                }
                return Vec::new();
            }
        };
        let mut files: Vec<PathBuf> = entries
            .filter_map(Result::ok)
            .map(|entry| entry.path())
            .filter(|path| is_session_file(path))
            .collect();
        files.sort();
        let mut sessions: Vec<Session> = files.iter().filter_map(|file| self.read(file)).collect();
        sessions.sort_by_key(|session| Reverse(session.updated_at));
        sessions
    }

    /// `None` si no existe, o si está dañada o tiene el id de otra, que además se registra.
    pub fn load(&self, id: &str) -> Option<Session> {
        let file = self.file_of(id).ok()?;
        file.is_file().then(|| self.read(&file))?
    }

    /// Guarda la sesión en el archivo de su id.
    ///
    /// # Errors
    /// Si el id no sirve de nombre de archivo o no se puede escribir. También se registra.
    pub fn save(&self, session: &Session) -> io::Result<()> {
        let result = self
            .file_of(&session.id)
            .and_then(|file| write_data(&file, &json::write(&session.to_json())));
        self.logged(
            result,
            &format!("No se pudo guardar la sesión {}", session.id),
        )
    }

    /// Borra la sesión. Que no exista no es un error.
    ///
    /// # Errors
    /// Si el id no sirve de nombre de archivo o no se puede borrar. También se registra.
    pub fn delete(&self, id: &str) -> io::Result<()> {
        let result = self.file_of(id).and_then(|file| remove_if_exists(&file));
        self.logged(result, &format!("No se pudo borrar la sesión {id}"))
    }

    /// Sin archivo, o con uno no válido, es un cierre correcto sin ninguna sesión abierta.
    pub fn read_state(&self) -> State {
        let closed = State {
            clean_exit: true,
            last_session_id: None,
        };
        if !self.state.is_file() {
            return closed;
        }
        match parse_state(&self.state) {
            Ok(state) => state,
            Err(error) => {
                self.log
                    .error("Estado de la aplicación no válido; se ignora", error);
                closed
            }
        }
    }

    /// # Errors
    /// Si no se puede escribir. También se registra.
    pub fn write_state(&self, state: &State) -> io::Result<()> {
        let mut map = Object::new();
        map.insert("cleanExit", state.clean_exit);
        map.insert("lastSessionId", state.last_session_id.as_ref());
        let result = write_data(&self.state, &json::write(&map.into()));
        self.logged(result, "No se pudo guardar el estado de la aplicación")
    }

    fn file_of(&self, id: &str) -> io::Result<PathBuf> {
        data_file(&self.sessions, id)
    }

    fn read(&self, file: &Path) -> Option<Session> {
        let session = read_text(file)
            .map_err(|e| e.to_string())
            .and_then(|text| json::parse(&text).map_err(|e| e.to_string()))
            .and_then(|value| Session::from_json(&value).map_err(|e| e.to_string()))
            .and_then(|session| {
                // Se guarda en el archivo de su id: si es otro, sustituiría a otra sesión.
                let own = self.file_of(&session.id).map_err(|e| e.to_string())?;
                if own.as_os_str().eq_ignore_ascii_case(file) {
                    Ok(session)
                } else {
                    Err(format!("tiene el id de otra sesión: {}", session.id))
                }
            });
        match session {
            Ok(session) => Some(session),
            Err(error) => {
                let name = file.file_name().unwrap_or_default().to_string_lossy();
                self.log
                    .error(&format!("Sesión dañada, se omite: {name}"), error);
                None
            }
        }
    }

    fn logged(&self, result: io::Result<()>, message: &str) -> io::Result<()> {
        if let Err(error) = &result {
            self.log.error(message, error);
        }
        result
    }
}

/// `sessions/state.json` y `sessions/sessions/` son restos de una versión anterior: se dejan como están.
fn is_session_file(path: &Path) -> bool {
    path.is_file()
        && path
            .file_name()
            .and_then(|name| name.to_str())
            .is_some_and(|name| name.ends_with(".json") && name != "state.json")
}

fn parse_state(file: &Path) -> Result<State, String> {
    let text = read_text(file).map_err(|e| e.to_string())?;
    let value = json::parse(&text).map_err(|e| e.to_string())?;
    let map = value.as_object().ok_or("no es un objeto")?;
    Ok(State {
        clean_exit: map.get("cleanExit") == Some(&Value::Bool(true)),
        last_session_id: match map.get("lastSessionId") {
            Some(id) => Some(id.as_str().ok_or("lastSessionId")?.to_owned()),
            None => None,
        },
    })
}
