//! Lógica de CodeBench sin dependencias de Tauri.
//!
//! Son públicos los módulos que usa la app (`src-tauri`). [`judge_cases`] lo es solo para sus pruebas de `tests/`.

#[cfg(not(windows))]
compile_error!(
    "CodeBench solo funciona en Windows: usa WebView2, Job Objects y el portapapeles del sistema"
);

pub mod alert;
pub mod browser;
pub mod clipboard;
pub mod compare;
pub mod config;
pub mod data_dir;
pub mod engine;
mod files;
pub mod generator;
pub mod history;
pub mod i18n;
pub mod json;
pub mod judge;
pub mod judge_cases;
mod language;
pub mod limits;
pub mod log;
pub mod markdown;
pub mod notes_store;
pub mod onli_run;
pub mod onli_state;
pub mod outbox;
pub mod problem;
pub mod problem_file;
pub mod process;
pub mod project;
pub mod sample;
pub mod session;
pub mod store;
pub mod submissions;
#[cfg(test)]
mod testing;
pub mod tools;
pub mod typed;
mod wide;

/// Color de fondo de la app (`Theme.BACKGROUND` de la versión Java).
pub const BACKGROUND: &str = "#191A1C";
