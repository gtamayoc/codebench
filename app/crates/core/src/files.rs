//! Lectura y escritura de los archivos de datos.

use std::fs::{self, File};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};

use uuid::Uuid;

/// Dos guardados simultáneos compartirían el archivo temporal.
static WRITING: Mutex<()> = Mutex::new(());

/// Lee como `new String(bytes, UTF_8)` de Java: los bytes no válidos pasan a U+FFFD.
pub(crate) fn read_text(path: &Path) -> io::Result<String> {
    Ok(String::from_utf8_lossy(&fs::read(path)?).into_owned())
}

/// `<carpeta>/<id>.json`. El id llega de un archivo o de la interfaz: no puede salir de la carpeta.
pub(crate) fn data_file(folder: &Path, id: &str) -> io::Result<PathBuf> {
    if id.is_empty() || id.contains(['/', '\\', ':']) || id == "." || id == ".." {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            format!("id de sesión no válido: {id}"),
        ));
    }
    Ok(folder.join(format!("{id}.json")))
}

pub(crate) fn remove_if_exists(file: &Path) -> io::Result<()> {
    match fs::remove_file(file) {
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(()),
        other => other,
    }
}

/// Escribe en un temporal propio y lo renombra sobre el destino: nunca queda un archivo a medias ni se pisa otro.
pub(crate) fn write_atomic(target: &Path, content: &str) -> io::Result<()> {
    let _guard = WRITING.lock().unwrap_or_else(PoisonError::into_inner);
    if let Some(folder) = target.parent() {
        fs::create_dir_all(folder)?;
    }
    let mut name = target.as_os_str().to_owned();
    let suffix = Uuid::new_v4().simple().to_string();
    name.push(format!(".{}.tmp", &suffix[..8]));
    let temporary = PathBuf::from(name);
    let mut file = File::create_new(&temporary)?;
    let written = file
        .write_all(content.as_bytes())
        .and_then(|()| file.sync_all());
    drop(file);
    let written = written.and_then(|()| fs::rename(&temporary, target));
    if written.is_err() {
        // El temporal es nuestro: no se deja en la carpeta del usuario.
        let _ = fs::remove_file(&temporary);
    }
    written
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn guardar_no_toca_un_tmp_del_usuario_ni_deja_restos_si_falla() {
        let folder = std::env::temp_dir().join(format!("cb-files-{}", Uuid::new_v4().simple()));
        let target = folder.join("data.txt");
        fs::create_dir_all(&folder).unwrap();
        fs::write(folder.join("data.txt.tmp"), "del usuario").unwrap();
        write_atomic(&target, "nuevo").unwrap();
        assert_eq!(fs::read_to_string(&target).unwrap(), "nuevo");
        assert_eq!(
            fs::read_to_string(folder.join("data.txt.tmp")).unwrap(),
            "del usuario"
        );
        // Una carpeta no se puede sustituir por un archivo.
        fs::create_dir(folder.join("ocupado")).unwrap();
        assert!(write_atomic(&folder.join("ocupado"), "x").is_err());
        assert_eq!(fs::read_dir(&folder).unwrap().count(), 3);
        fs::remove_dir_all(&folder).unwrap();
    }
}
