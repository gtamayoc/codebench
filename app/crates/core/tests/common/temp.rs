//! Una carpeta desechable con la forma de la carpeta de datos.

use std::env;
use std::fs;
use std::path::PathBuf;

use codebench_core::log::Log;
use codebench_core::store::SessionStore;
use uuid::Uuid;

/// Carpeta desechable.
pub struct Temp(pub PathBuf);

impl Temp {
    pub fn new() -> Self {
        let folder = env::temp_dir().join(format!("codebench-test-{}", Uuid::new_v4()));
        fs::create_dir_all(&folder).unwrap();
        Self(folder)
    }

    pub fn workspace(&self) -> PathBuf {
        self.0.join("workspace")
    }

    pub fn store(&self) -> SessionStore {
        SessionStore::new(&self.workspace(), Log::new(&self.0))
    }

    pub fn log(&self) -> String {
        fs::read_to_string(self.0.join("logs/codebench.log")).unwrap_or_default()
    }

    pub fn write(&self, path: &str, content: &str) {
        let file = self.workspace().join(path);
        fs::create_dir_all(file.parent().unwrap()).unwrap();
        fs::write(file, content).unwrap();
    }

    pub fn read(&self, path: &str) -> String {
        fs::read_to_string(self.workspace().join(path)).unwrap()
    }
}

impl Drop for Temp {
    fn drop(&mut self) {
        // Sin fallar: taparía el fallo de la prueba. Un programa que siga cerrándose puede retener la carpeta.
        if let Err(error) = fs::remove_dir_all(&self.0) {
            eprintln!("no se pudo borrar {}: {error}", self.0.display());
        }
    }
}
