//! Lectura y escritura de los archivos de datos.

use std::fs::{self, File};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};

use uuid::Uuid;

/// Un guardado cada vez: si dos del mismo archivo coinciden, gana el último en llegar y no el que antes termine de
/// escribir. Abarca `sync_all`, que es casi todo el tiempo, porque sin él se perdería ese orden.
static WRITING: Mutex<()> = Mutex::new(());

/// Copias que se guardan de un archivo dañado. Un archivo que se daña más veces no lo arregla otra copia.
const MAX_COPIES: usize = 20;

/// Lee como `new String(bytes, UTF_8)` de Java: los bytes no válidos pasan a U+FFFD. Lo que se lee así se guarda con
/// [`write_data`], que no pierde el original.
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

/// [`write_atomic`] para los archivos que se leen con [`read_text`]: si el que había no era UTF-8, leerlo cambió algo y
/// el original se queda aparte. Lo que ya está escrito no se escribe otra vez: cuesta decenas de milisegundos.
pub(crate) fn write_data(target: &Path, content: &str) -> io::Result<()> {
    match fs::read(target) {
        Ok(previous) if previous == content.as_bytes() => return Ok(()),
        Ok(previous) if std::str::from_utf8(&previous).is_err() => keep_damaged(target, &previous)?,
        Err(error) if error.kind() != io::ErrorKind::NotFound => return Err(error),
        _ => {}
    }
    write_atomic(target, content)
}

/// Guarda el contenido de un archivo dañado en `<archivo>.corrupt`, `<archivo>.corrupt-2`… No sustituye ninguna copia
/// ni repite una que ya está.
pub(crate) fn keep_damaged(file: &Path, content: &[u8]) -> io::Result<()> {
    for number in 1..=MAX_COPIES {
        let mut name = file.as_os_str().to_owned();
        name.push(".corrupt");
        if number > 1 {
            name.push(format!("-{number}"));
        }
        let copy = PathBuf::from(name);
        match File::create_new(&copy) {
            Ok(mut created) => {
                let written = created.write_all(content);
                drop(created);
                if written.is_err() {
                    // A medias no sirve, y ocuparía el sitio de una entera.
                    let _ = fs::remove_file(&copy);
                }
                return written;
            }
            Err(error) if error.kind() == io::ErrorKind::AlreadyExists => {
                if fs::read(&copy).is_ok_and(|kept| kept == content) {
                    return Ok(());
                }
            }
            Err(error) => return Err(error),
        }
    }
    Err(io::Error::other(format!(
        "ya hay {MAX_COPIES} copias de {}",
        file.display()
    )))
}

#[cfg(test)]
mod tests {
    use std::thread;

    use super::*;
    use crate::testing::Folder;

    fn names(folder: &Path) -> Vec<String> {
        let entries = fs::read_dir(folder).expect("la carpeta de la prueba existe");
        let mut names: Vec<String> = entries
            .map(|entry| entry.expect("entrada legible").file_name())
            .map(|name| name.to_string_lossy().into_owned())
            .collect();
        names.sort();
        names
    }

    fn read(file: PathBuf) -> String {
        fs::read_to_string(&file).unwrap_or_else(|error| panic!("{}: {error}", file.display()))
    }

    #[test]
    fn guardar_no_toca_un_tmp_del_usuario_ni_deja_restos_si_falla() {
        let folder = Folder::new();
        fs::write(folder.join("data.txt.tmp"), "del usuario").expect("escribir el .tmp");
        write_atomic(&folder.join("data.txt"), "nuevo").expect("guardar");
        assert_eq!(read(folder.join("data.txt")), "nuevo");
        assert_eq!(read(folder.join("data.txt.tmp")), "del usuario");
        // Una carpeta no se puede sustituir por un archivo.
        fs::create_dir(folder.join("ocupado")).expect("crear la carpeta");
        assert!(write_atomic(&folder.join("ocupado"), "x").is_err());
        assert_eq!(names(&folder), ["data.txt", "data.txt.tmp", "ocupado"]);
    }

    #[test]
    fn los_guardados_simultaneos_terminan_enteros() {
        let folder = Folder::new();
        let text = |n: usize| n.to_string().repeat(5_000);
        thread::scope(|scope| {
            for n in 0..8 {
                let folder = &folder;
                scope.spawn(move || {
                    write_atomic(&folder.join(format!("{n}.txt")), &text(n)).expect("uno propio");
                    write_atomic(&folder.join("comun.txt"), &text(n)).expect("el mismo");
                });
            }
        });
        for n in 0..8 {
            assert_eq!(read(folder.join(format!("{n}.txt"))), text(n));
        }
        let shared = read(folder.join("comun.txt"));
        assert!((0..8).any(|n| shared == text(n)), "mezclado: {shared}");
        assert_eq!(names(&folder).len(), 9);
    }

    #[test]
    fn las_copias_de_un_archivo_danado_tienen_tope() {
        let folder = Folder::new();
        let file = folder.join("data.json");
        for n in 0..MAX_COPIES {
            keep_damaged(&file, n.to_string().as_bytes()).expect("cabe otra copia");
        }
        assert!(keep_damaged(&file, b"una mas").is_err());
        keep_damaged(&file, b"0").expect("la primera ya estaba");
        assert_eq!(names(&folder).len(), MAX_COPIES);
        assert_eq!(read(folder.join("data.json.corrupt")), "0");
    }
}
