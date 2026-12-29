//! Los últimos envíos de cada problema (`workspace/submissions/<id de sesión>.json`), con su código.

use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};
use std::{fs, io};

use serde::{Deserialize, Serialize};

use crate::engine::submit::Verdict;
use crate::files::{data_file, keep_damaged, read_text, remove_if_exists, write_data};
use crate::language::Language;
use crate::log::Log;

pub const KEPT: usize = 50;

/// Añadir es leer, cambiar y escribir el archivo entero: dos a la vez perderían un envío. Es del proceso y no de cada
/// almacén porque cada comando crea el suyo.
static CHANGING: Mutex<()> = Mutex::new(());

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Entry {
    /// Milisegundos desde la época Unix.
    pub at: i64,
    pub language: Language,
    pub verdict: Verdict,
    pub passed: usize,
    pub total: usize,
    /// Nanosegundos del caso más lento.
    pub slowest_nanos: u64,
    /// -1 si no se midió.
    pub heap_used_bytes: i64,
    pub code: String,
}

pub struct SubmissionStore {
    folder: PathBuf,
    log: Log,
}

impl SubmissionStore {
    pub fn new(workspace: &Path, log: Log) -> Self {
        Self {
            folder: workspace.join("submissions"),
            log,
        }
    }

    /// Del más reciente al más antiguo. Un archivo dañado se registra y se conserva.
    pub fn list(&self, id: &str) -> Vec<Entry> {
        let entries = data_file(&self.folder, id).and_then(|file| read(&file));
        entries.unwrap_or_else(|error| {
            self.log
                .error(&format!("Envíos dañados, se omiten: {id}"), error);
            Vec::new()
        })
    }

    /// Anota un envío y descarta los que pasen de [`KEPT`]. Si lo guardado está dañado, se aparta en
    /// `<id>.json.corrupt` y se empieza de nuevo.
    ///
    /// # Errors
    /// Si el id no sirve como nombre de archivo, si no se puede leer o apartar lo guardado o si no se puede escribir.
    /// Entonces lo guardado no cambia. También queda en el registro.
    pub fn add(&self, id: &str, entry: Entry) -> io::Result<()> {
        let _guard = CHANGING.lock().unwrap_or_else(PoisonError::into_inner);
        let result = data_file(&self.folder, id).and_then(|file| {
            let mut entries = match read(&file) {
                Err(error) if error.kind() == io::ErrorKind::InvalidData => {
                    // Aún se puede recuperar algo a mano: no se escribe encima sin una copia.
                    keep_damaged(&file, &fs::read(&file)?)?;
                    self.log
                        .error(&format!("Envíos dañados, se apartan: {id}"), error);
                    Vec::new()
                }
                read => read?,
            };
            entries.insert(0, entry);
            entries.truncate(KEPT);
            write_data(&file, &serde_json::to_string(&entries)?)
        });
        self.logged(result, &format!("No se pudo guardar el envío de {id}"))
    }

    /// Borra los envíos de la sesión, si los hay.
    ///
    /// # Errors
    /// Si el id no sirve como nombre de archivo o no se puede borrar. También queda en el registro.
    pub fn delete(&self, id: &str) -> io::Result<()> {
        let _guard = CHANGING.lock().unwrap_or_else(PoisonError::into_inner);
        let result = data_file(&self.folder, id).and_then(|file| remove_if_exists(&file));
        self.logged(result, &format!("No se pudieron borrar los envíos de {id}"))
    }

    fn logged(&self, result: io::Result<()>, message: &str) -> io::Result<()> {
        if let Err(error) = &result {
            self.log.error(message, error);
        }
        result
    }
}

/// Los envíos de un archivo; ninguno si no existe. `InvalidData` si está dañado: los demás errores son del disco.
fn read(file: &Path) -> io::Result<Vec<Entry>> {
    if !file.is_file() {
        return Ok(Vec::new());
    }
    serde_json::from_str(&read_text(file)?)
        .map_err(|error| io::Error::new(io::ErrorKind::InvalidData, error))
}
