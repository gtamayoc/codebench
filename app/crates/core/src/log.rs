//! Registro local de errores en `logs/codebench.log`, con el formato de la app Java.

use std::fmt::Display;
use std::fs::{self, OpenOptions};
use std::io::{self, Write};
use std::path::{Path, PathBuf};

use windows_sys::Win32::Foundation::SYSTEMTIME;
use windows_sys::Win32::System::SystemInformation::GetLocalTime;

#[derive(Clone, Debug)]
pub struct Log {
    file: PathBuf,
}

impl Log {
    pub fn new(data_root: &Path) -> Self {
        Self {
            file: data_root.join("logs").join("codebench.log"),
        }
    }

    /// Nunca falla: si no puede escribir, la aplicación sigue.
    pub fn error(&self, message: &str, cause: impl Display) {
        let line = format!("{} ERROR {message}\n{cause}\n", timestamp());
        let _ = self.append(&line);
    }

    fn append(&self, line: &str) -> io::Result<()> {
        if let Some(folder) = self.file.parent() {
            fs::create_dir_all(folder)?;
        }
        let mut file = OpenOptions::new()
            .create(true)
            .append(true)
            .open(&self.file)?;
        file.write_all(line.as_bytes())
    }
}

/// Hora local como `yyyy-MM-dd HH:mm:ss`.
fn timestamp() -> String {
    let mut now = SYSTEMTIME::default();
    // SAFETY: GetLocalTime solo escribe en la estructura que se le pasa, que vive durante la llamada.
    unsafe { GetLocalTime(&mut now) };
    format!(
        "{:04}-{:02}-{:02} {:02}:{:02}:{:02}",
        now.wYear, now.wMonth, now.wDay, now.wHour, now.wMinute, now.wSecond
    )
}
