//! Carpeta de datos: junto al `.exe`, o en `%LOCALAPPDATA%\CodeBench\data` si allí no se puede escribir.
//! Dentro, `workspace/` y `logs/` como en la app Java.

use std::env;
use std::fs::{self, OpenOptions};
use std::io;
use std::path::{Path, PathBuf};

use uuid::Uuid;
use windows_sys::Win32::Foundation::ERROR_FILE_NOT_FOUND;

use crate::log::Log;

#[derive(Clone, Debug)]
pub struct DataDir {
    pub root: PathBuf,
    /// La carpeta del `.exe` es de solo lectura: conviene avisar al usuario de dónde quedan sus datos.
    pub is_fallback: bool,
}

impl DataDir {
    /// La carpeta de datos de este programa. Ver [`resolve`](Self::resolve).
    ///
    /// # Errors
    /// Si Windows no dice dónde está el `.exe`, o si no hay dónde guardar los datos.
    pub fn for_current_exe() -> io::Result<Self> {
        let exe = env::current_exe()?;
        let folder = exe
            .parent()
            .ok_or_else(|| io::Error::other("el ejecutable no está en una carpeta"))?;
        let local = env::var_os("LOCALAPPDATA").map(PathBuf::from);
        Self::resolve(folder, local.as_deref())
    }

    /// Para saber si puede usar `exe_dir`, crea en ella un archivo y lo borra. La de respaldo se crea si no existe.
    ///
    /// # Errors
    /// Si hace falta la de respaldo y no hay `local_app_data`, o no se puede crear.
    pub fn resolve(exe_dir: &Path, local_app_data: Option<&Path>) -> io::Result<Self> {
        // Con otro fallo los datos siguen junto al `.exe`: cambiar de carpeta escondería las sesiones del usuario.
        if !try_writing(exe_dir).is_err_and(|error| is_read_only(&error)) {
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
fn try_writing(folder: &Path) -> io::Result<()> {
    let probe = folder.join(format!(".cb-escritura-{}.tmp", Uuid::new_v4().simple()));
    OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&probe)?;
    let _ = fs::remove_file(&probe);
    Ok(())
}

/// El fallo dice que nunca se podrá escribir, no que haya salido mal esta vez (disco lleno, archivo en uso, red caída).
fn is_read_only(error: &io::Error) -> bool {
    use io::ErrorKind::{PermissionDenied, ReadOnlyFilesystem};
    // Crear un archivo no debería dar «archivo no encontrado» si la carpeta existe, y el programa está en ella. Es lo que
    // ven algunos programas con el «acceso controlado a carpetas» de Windows. `ErrorKind::NotFound` no sirve para
    // distinguirlo: también incluye la red caída.
    let blocked = i32::try_from(ERROR_FILE_NOT_FOUND).ok();
    matches!(error.kind(), PermissionDenied | ReadOnlyFilesystem) || error.raw_os_error() == blocked
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn solo_una_carpeta_de_solo_lectura_cambia_la_de_datos() {
        // Acceso denegado, disco protegido contra escritura y archivo no encontrado.
        for code in [5, 19, 2] {
            assert!(is_read_only(&io::Error::from_raw_os_error(code)), "{code}");
        }
        // Archivo en uso, disco lleno, red no encontrada, ruta no encontrada y error de E/S.
        for code in [32, 112, 53, 3, 1117] {
            assert!(!is_read_only(&io::Error::from_raw_os_error(code)), "{code}");
        }
    }
}
