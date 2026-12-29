//! Notas de un proyecto: `notes.md` (la principal) y `notes/*.md`. Leer y listar no crea nada.

use std::fs;
use std::io::{self, Write};
use std::path::{Path, PathBuf};

use crate::onli_state::project_key;
use crate::project;

const FOLDER: &str = "notes";
const ROOT: &str = "notes.md";
/// Nombres que se prueban al crear una nota: base, base-2, base-3…
const MAX_NAMES: u32 = 1000;

/// La nota principal. Puede no existir: entonces está vacía. Lee la carpeta del proyecto, por las mayúsculas del nombre.
pub fn root_file(project: &Path) -> PathBuf {
    on_disk(project, ROOT)
}

/// La carpeta `notes/`. Puede no existir. Lee la del proyecto, por las mayúsculas del nombre.
pub fn folder(project: &Path) -> PathBuf {
    on_disk(project, FOLDER)
}

/// Con las mayúsculas que tenga en el disco: la interfaz compara las rutas como texto.
fn on_disk(parent: &Path, name: &str) -> PathBuf {
    fs::read_dir(parent)
        .into_iter()
        .flatten()
        .filter_map(Result::ok)
        .find(|entry| entry.file_name().eq_ignore_ascii_case(name))
        .map_or_else(|| parent.join(name), |entry| entry.path())
}

fn is_markdown(path: &Path) -> bool {
    path.file_name()
        .is_some_and(|n| n.to_string_lossy().to_lowercase().ends_with(".md"))
}

/// Los `.md` de `notes/`, por nombre sin distinguir mayúsculas.
///
/// # Errors
/// Si `notes/` existe y no se puede listar.
pub fn extra_files(project: &Path) -> io::Result<Vec<PathBuf>> {
    let folder = folder(project);
    if !folder.is_dir() {
        return Ok(Vec::new());
    }
    let mut files = Vec::new();
    for entry in fs::read_dir(folder)? {
        let path = entry?.path();
        if path.is_file() && is_markdown(&path) {
            files.push(path);
        }
    }
    files.sort_by_cached_key(|path| {
        let name = path
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned();
        (name.to_lowercase(), name)
    });
    Ok(files)
}

/// `notes.md` de la raíz o un `.md` directo de `notes/` que exista.
pub fn is_note(project: &Path, file: &Path) -> bool {
    if !file.is_file() {
        return false;
    }
    let key = |p: &Path| project_key(&p.to_string_lossy());
    key(file) == key(&root_file(project))
        || (is_markdown(file)
            && file
                .parent()
                .is_some_and(|parent| key(parent) == key(&folder(project))))
}

/// Crea `notes/<base>.md` (o `-2`, `-3`…) con el texto. Nunca sobrescribe.
///
/// # Errors
/// `InvalidInput` si `base_name` no es un nombre simple válido en Windows o si `notes/` es un enlace que sale del
/// proyecto. También si no se puede escribir o si ya hay mil notas con ese nombre.
pub fn create(project: &Path, base_name: &str, text: &str) -> io::Result<PathBuf> {
    let folder = folder(project);
    if project::name_problem(base_name).is_some()
        || project::ensure_inside(project, &folder.join(base_name)).is_err()
    {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            format!("nombre de nota no válido: {base_name}"),
        ));
    }
    fs::create_dir_all(&folder)?;
    for n in 1..=MAX_NAMES {
        let name = if n == 1 {
            format!("{base_name}.md")
        } else {
            format!("{base_name}-{n}.md")
        };
        let file = folder.join(name);
        match fs::File::create_new(&file) {
            Ok(mut created) => {
                let written = created.write_all(text.as_bytes());
                drop(created);
                if let Err(error) = written {
                    // Una nota vacía o a medias parecería del usuario.
                    let _ = fs::remove_file(&file);
                    return Err(error);
                }
                return Ok(file);
            }
            Err(error) if error.kind() == io::ErrorKind::AlreadyExists => {}
            Err(error) => return Err(error),
        }
    }
    Err(io::Error::other(format!(
        "no hay nombre libre para {base_name}"
    )))
}
