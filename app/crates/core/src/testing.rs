//! Utilidades de las pruebas internas. Las de `tests/` usan `common::Temp`.

use std::fs;
use std::ops::Deref;
use std::path::{Path, PathBuf};

use uuid::Uuid;

/// Carpeta desechable: se borra al terminar la prueba, también si falla.
pub(crate) struct Folder(PathBuf);

impl Folder {
    pub(crate) fn new() -> Self {
        let folder = std::env::temp_dir().join(format!("codebench-test-{}", Uuid::new_v4()));
        fs::create_dir_all(&folder).expect("carpeta temporal de la prueba");
        Self(folder)
    }
}

impl Deref for Folder {
    type Target = Path;

    fn deref(&self) -> &Path {
        &self.0
    }
}

impl Drop for Folder {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}
