//! Carpeta de datos: junto al `.exe`, o en `%LOCALAPPDATA%\CodeBench\data` si allí no se puede escribir.
//! Dentro, `workspace/` y `logs/` como en la app Java.

use std::env;
use std::fs::{self, OpenOptions};
use std::io;
use std::path::{Path, PathBuf};

use uuid::Uuid;

use crate::log::Log;

#[derive(Clone, Debug)]
pub struct DataDir {
    pub root: PathBuf,
    /// La carpeta del `.exe` es de solo lectura: conviene avisar al usuario de dónde quedan sus datos.
    pub is_fallback: bool,
}

impl DataDir {
    pub fn for_current_exe() -> io::Result<Self> {
        let exe = env::current_exe()?;
        let folder = exe
            .parent()
            .ok_or_else(|| io::Error::other("el ejecutable no está en una carpeta"))?;
        let local = env::var_os("LOCALAPPDATA").map(PathBuf::from);
        Self::resolve(folder, local.as_deref())
    }

    pub fn resolve(exe_dir: &Path, local_app_data: Option<&Path>) -> io::Result<Self> {
        if can_write(exe_dir) {
            return Ok(Self {
                root: exe_dir.to_path_buf(),
                is_fallback: false,
            });
        }
        let root = local_app_data
            .ok_or_else(|| io::Error::other("no existe LOCALAPPDATA"))?
            .join("CodeBench")
            .join("data");
        fs::create_dir_all(&root)?;
        Ok(Self {
            root,
            is_fallback: true,
        })
    }

    pub fn workspace(&self) -> PathBuf {
        self.root.join("workspace")
    }

    pub fn log(&self) -> Log {
        Log::new(&self.root)
    }
}

/// Se prueba creando un archivo: los permisos de Windows no se deducen de los atributos.
fn can_write(folder: &Path) -> bool {
    let probe = folder.join(format!(".cb-escritura-{}.tmp", Uuid::new_v4().simple()));
    match OpenOptions::new().write(true).create_new(true).open(&probe) {
        Ok(_) => {
            let _ = fs::remove_file(&probe);
            true
        }
        Err(_) => false,
    }
}
