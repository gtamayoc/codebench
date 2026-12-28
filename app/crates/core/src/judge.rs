//! Casos juez de un problema (`workspace/judge/<id de sesión>.json`): los que se prueban al enviar.
//!
//! Van aparte de la sesión, que se guarda entera tras cada edición y que la app Java reescribe sin lo que no
//! conoce. La app Java no lee estos archivos, así que aquí sí se usa `serde_json`.

use std::io;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};

use crate::files::{data_file, read_text, remove_if_exists, write_atomic};
use crate::json;
use crate::language::Language;
use crate::limits::Limits;
use crate::log::Log;
use crate::problem::Signature;

pub const FORMAT: u32 = 1;
pub const DEFAULT_TIME_LIMIT_MS: u64 = 2_000;
pub const MIN_TIME_LIMIT_MS: u64 = 500;
pub const MAX_TIME_LIMIT_MS: u64 = 15_000;

/// La solución que calcula lo esperado: una copia, no cambia al editar la del usuario.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct Reference {
    /// `JAVA` o `KOTLIN`.
    pub language: Language,
    pub code: String,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct JudgeCase {
    /// `nombre = valor`, como en un caso tipado.
    pub input: String,
    /// `None`: la referencia no llegó a tiempo y el caso solo comprueba el límite.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub expected: Option<String>,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Judge {
    pub format_version: u32,
    pub time_limit_ms: u64,
    #[serde(default)]
    pub limits: Vec<Limits>,
    #[serde(default)]
    pub seed: i64,
    /// `None` en un juez importado: se puede enviar, pero no volver a generar.
    #[serde(default)]
    pub reference: Option<Reference>,
    /// La firma y los límites del enunciado con los que se crearon los casos.
    #[serde(default)]
    pub fingerprint: String,
    pub cases: Vec<JudgeCase>,
}

impl Judge {
    pub fn timing_only(&self) -> usize {
        self.cases.iter().filter(|c| c.expected.is_none()).count()
    }

    /// `true` si la firma o las restricciones ya no son las que dieron lugar a los casos.
    pub fn is_outdated(&self, signature: Option<&Signature>, constraints: &str) -> bool {
        // Sin huella no se sabe si algo cambió: se da por anticuado.
        !signature.is_some_and(|signature| {
            fingerprint(signature, constraints).is_ok_and(|now| now == self.fingerprint)
        })
    }
}

/// Cambia si cambian la firma o los límites que se leen de las restricciones; corregir una errata no cuenta.
///
/// # Errors
/// Si los límites no se pueden escribir como JSON.
pub fn fingerprint(signature: &Signature, constraints: &str) -> serde_json::Result<String> {
    let limits = crate::limits::detect(signature, constraints);
    let limits = serde_json::to_string(&limits)?;
    let digest = Sha256::digest(json::write(&signature.to_json()) + &limits);
    Ok(digest.iter().take(8).map(|b| format!("{b:02x}")).collect())
}

pub struct JudgeStore {
    folder: PathBuf,
    log: Log,
}

impl JudgeStore {
    pub fn new(workspace: &Path, log: Log) -> Self {
        Self {
            folder: workspace.join("judge"),
            log,
        }
    }

    /// `None` si no hay juez o el archivo está dañado, que se registra y se deja en su sitio.
    ///
    /// Un límite de tiempo imposible se registra y se cambia por el predeterminado: los casos siguen sirviendo.
    pub fn load(&self, id: &str) -> Option<Judge> {
        let file = data_file(&self.folder, id).ok()?;
        if !file.is_file() {
            return None;
        }
        let judge = read_text(&file)
            .map_err(|e| e.to_string())
            .and_then(|text| serde_json::from_str::<Judge>(&text).map_err(|e| e.to_string()))
            .and_then(|judge| match judge.format_version {
                FORMAT => Ok(judge),
                other => Err(format!("formato {other}")),
            });
        let mut judge = judge
            .map_err(|error| {
                self.log
                    .error(&format!("Casos juez dañados, se omiten: {id}"), error);
            })
            .ok()?;
        if !(MIN_TIME_LIMIT_MS..=MAX_TIME_LIMIT_MS).contains(&judge.time_limit_ms) {
            self.log.error(
                &format!("Límite de tiempo no válido, se usa {DEFAULT_TIME_LIMIT_MS} ms: {id}"),
                format!("{} ms", judge.time_limit_ms),
            );
            judge.time_limit_ms = DEFAULT_TIME_LIMIT_MS;
        }
        Some(judge)
    }

    /// Sustituye los casos juez de la sesión.
    ///
    /// # Errors
    /// Si el id no sirve como nombre de archivo o no se puede escribir. También queda en el registro.
    pub fn save(&self, id: &str, judge: &Judge) -> io::Result<()> {
        let result = data_file(&self.folder, id)
            .and_then(|file| write_atomic(&file, &serde_json::to_string(judge)?));
        self.logged(
            result,
            &format!("No se pudieron guardar los casos juez {id}"),
        )
    }

    /// Borra los casos juez de la sesión, si los hay.
    ///
    /// # Errors
    /// Si el id no sirve como nombre de archivo o no se puede borrar. También queda en el registro.
    pub fn delete(&self, id: &str) -> io::Result<()> {
        let result = data_file(&self.folder, id).and_then(|file| remove_if_exists(&file));
        self.logged(
            result,
            &format!("No se pudieron borrar los casos juez {id}"),
        )
    }

    fn logged(&self, result: io::Result<()>, message: &str) -> io::Result<()> {
        if let Err(error) = &result {
            self.log.error(message, error);
        }
        result
    }
}
