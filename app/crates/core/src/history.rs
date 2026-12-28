//! Historial de ejecuciones en SQLite (`workspace/history.db`), con el mismo esquema que la app Java.
//! Si la base no se puede usar, la app sigue sin historial.

use std::fs;
use std::path::{Path, PathBuf};

use rusqlite::{Connection, params};

use crate::log::Log;
use crate::session::now_ms;

const SCHEMA: &str = "CREATE TABLE IF NOT EXISTS executions (\
    id INTEGER PRIMARY KEY AUTOINCREMENT, \
    session_id TEXT NOT NULL, \
    created_at INTEGER NOT NULL, \
    kind TEXT NOT NULL, \
    status TEXT NOT NULL, \
    summary TEXT, \
    compile_ms REAL, \
    run_ms REAL, \
    jvm_ms REAL, \
    heap_used_bytes INTEGER, \
    heap_max_bytes INTEGER, \
    jvm_used_bytes INTEGER)";

/// Una ejecución. `None` es un valor no disponible.
#[derive(Clone, Copy, Debug, Default)]
pub struct Execution<'a> {
    pub session_id: &'a str,
    pub kind: &'a str,
    pub status: &'a str,
    pub summary: Option<&'a str>,
    pub compile_ms: Option<f64>,
    pub run_ms: Option<f64>,
    pub jvm_ms: Option<f64>,
    pub heap_used_bytes: Option<i64>,
    pub heap_max_bytes: Option<i64>,
    pub jvm_used_bytes: Option<i64>,
}

/// Abre la base en cada operación, como la app Java: no queda ninguna conexión abierta entre ejecuciones.
#[derive(Clone, Debug)]
pub struct History {
    file: PathBuf,
    log: Log,
}

impl History {
    /// Abre o crea la base. `None` si no se puede usar, y queda registrado.
    pub fn open(workspace: &Path, log: Log) -> Option<Self> {
        if let Err(error) = fs::create_dir_all(workspace) {
            log.error("No se pudo crear la carpeta del historial", error);
            return None;
        }
        let file = workspace.join("history.db");
        match prepare(&file) {
            Ok(()) => Some(Self { file, log }),
            Err(error) => {
                log.error("Historial no disponible", error);
                None
            }
        }
    }

    pub fn record(&self, execution: &Execution) {
        if let Err(error) = self.insert(execution) {
            self.log
                .error("No se pudo registrar la ejecución en el historial", error);
        }
    }

    /// Número de ejecuciones guardadas de una sesión.
    pub fn count(&self, session_id: &str) -> i64 {
        let count = Connection::open(&self.file).and_then(|connection| {
            connection.query_row(
                "SELECT COUNT(*) FROM executions WHERE session_id = ?1",
                [session_id],
                |row| row.get(0),
            )
        });
        count.unwrap_or_else(|error| {
            self.log.error("No se pudo consultar el historial", error);
            0
        })
    }

    fn insert(&self, e: &Execution) -> rusqlite::Result<()> {
        Connection::open(&self.file)?.execute(
            "INSERT INTO executions (session_id, created_at, kind, status, summary, compile_ms, run_ms, jvm_ms, \
             heap_used_bytes, heap_max_bytes, jvm_used_bytes) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11)",
            params![
                e.session_id,
                now_ms(),
                e.kind,
                e.status,
                e.summary,
                e.compile_ms,
                e.run_ms,
                e.jvm_ms,
                e.heap_used_bytes,
                e.heap_max_bytes,
                e.jvm_used_bytes,
            ],
        )?;
        Ok(())
    }
}

fn prepare(file: &Path) -> rusqlite::Result<()> {
    let connection = Connection::open(file)?;
    // El PRAGMA devuelve el modo que queda; si WAL no es posible, se sigue con el que haya.
    connection.query_row("PRAGMA journal_mode=WAL", [], |_| Ok(()))?;
    connection.execute(SCHEMA, [])?;
    Ok(())
}
