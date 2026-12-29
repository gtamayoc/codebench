//! Archivos de un proyecto de OnliCode. Todo lo que cambia el disco comprueba que no sale de la carpeta del
//! proyecto y que los nombres son válidos en Windows.

use std::collections::VecDeque;
use std::fs;
use std::io;
use std::path::{Component, Path, PathBuf};

use serde::Serialize;

use crate::files::write_atomic;
use crate::onli_state::project_key;

/// Lo más grande que se abre en el editor.
pub const MAX_FILE_BYTES: u64 = 2 * 1024 * 1024;
/// Tope de entradas del árbol, para que una carpeta enorme no bloquee la ventana.
const MAX_ENTRIES: usize = 20_000;
const MAIN_JAVA: &str = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, World!\");\n    }\n}\n";

/// Un fallo, con la clave del texto que lo explica y su argumento.
#[derive(Debug, PartialEq, Serialize)]
pub struct Problem {
    pub key: &'static str,
    pub arg: String,
}

impl Problem {
    pub(crate) fn new(key: &'static str, arg: impl Into<String>) -> Self {
        Self {
            key,
            arg: arg.into(),
        }
    }
}

/// Problema de un nombre simple (sin carpetas), o nada si Windows lo admite.
pub fn name_problem(name: &str) -> Option<Problem> {
    if let Some(c) = name.chars().find(|&c| c < ' ' || "<>:\"|?*\\/".contains(c)) {
        let shown = if c < ' ' { ' ' } else { c };
        return Some(Problem::new("name.forbidden", shown));
    }
    if name.is_empty() || name.ends_with('.') || name.ends_with(' ') {
        return Some(Problem::new("name.ending", ""));
    }
    let base = name
        .split('.')
        .next()
        .unwrap_or_default()
        .trim()
        .to_ascii_lowercase();
    let numbered = |prefix: &str| {
        base.strip_prefix(prefix)
            .is_some_and(|n| n.len() == 1 && matches!(n.as_bytes()[0], b'1'..=b'9'))
    };
    let reserved = matches!(base.as_str(), "con" | "prn" | "aux" | "nul")
        || numbered("com")
        || numbered("lpt");
    reserved.then(|| Problem::new("name.reserved", base.to_ascii_uppercase()))
}

/// Como [`name_problem`], admitiendo subcarpetas (`util/Datos.java`). No permite salir con `..`.
pub fn path_problem(path: &str) -> Option<Problem> {
    path.split(['/', '\\']).find_map(name_problem)
}

/// `path` es el proyecto o algo dentro de él, comparando los nombres.
fn is_inside(root: &Path, path: &Path) -> bool {
    let (root, path) = (
        project_key(&root.to_string_lossy()),
        project_key(&path.to_string_lossy()),
    );
    path == root || path.starts_with(&format!("{}\\", root.trim_end_matches('\\')))
}

fn outside(path: &Path) -> Problem {
    Problem::new("onlicode.openFailed", path.to_string_lossy())
}

/// `path` es el proyecto o algo dentro de él, sin contar `.` ni `..` ni seguir enlaces que salgan.
///
/// Si `path` mismo es un enlace no se sigue: crearlo, renombrarlo o borrarlo no toca su destino. Para leer o ejecutar lo
/// que hay en él está [`ensure_target_inside`].
///
/// # Errors
/// `onlicode.openFailed` si está fuera, si pasa por una carpeta enlazada que sale o si el proyecto no existe.
pub fn ensure_inside(root: &Path, path: &Path) -> Result<(), Problem> {
    let outside = || outside(path);
    if path
        .components()
        .any(|c| matches!(c, Component::ParentDir | Component::CurDir))
    {
        return Err(outside());
    }
    if !is_inside(root, path) {
        return Err(outside());
    }
    // Una unión dentro del proyecto puede apuntar fuera: se comprueba la carpeta real que contiene la ruta.
    let real_root = fs::canonicalize(root).map_err(|_| outside())?;
    let existing = path
        .ancestors()
        .skip(1)
        .find(|p| p.exists())
        .ok_or_else(outside)?;
    let same_as_root = project_key(&path.to_string_lossy()) == project_key(&root.to_string_lossy());
    if same_as_root
        || is_inside(
            &real_root,
            &fs::canonicalize(existing).map_err(|_| outside())?,
        )
    {
        Ok(())
    } else {
        Err(outside())
    }
}

/// Como [`ensure_inside`], y si `path` es un enlace su destino también está en el proyecto.
///
/// # Errors
/// `onlicode.openFailed` si la ruta o su destino están fuera. Que no exista no es un error: lo dará quien la lea.
pub fn ensure_target_inside(root: &Path, path: &Path) -> Result<(), Problem> {
    ensure_inside(root, path)?;
    let real_root = fs::canonicalize(root).map_err(|_| outside(path))?;
    let inside = match fs::canonicalize(path) {
        Ok(real) => is_inside(&real_root, &real),
        Err(error) => error.kind() == io::ErrorKind::NotFound,
    };
    if inside { Ok(()) } else { Err(outside(path)) }
}

/// Lee un archivo de texto UTF-8 del proyecto. Un binario falla, en vez de mostrarse dañado y guardarse así.
///
/// # Errors
/// `onlicode.openFailed` si está fuera, aunque sea a través de un enlace, o no se puede leer. `onlicode.fileTooBig` si
/// pasa de [`MAX_FILE_BYTES`]. `onlicode.notText` si no es texto UTF-8.
pub fn read_text(root: &Path, file: &Path) -> Result<String, Problem> {
    ensure_target_inside(root, file)?;
    let name = || {
        file.file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned()
    };
    let failed = |_| Problem::new("onlicode.openFailed", name());
    if fs::metadata(file).map_err(failed)?.len() > MAX_FILE_BYTES {
        return Err(Problem::new("onlicode.fileTooBig", name()));
    }
    let bytes = fs::read(file).map_err(failed)?;
    let text = (!bytes.contains(&0))
        .then(|| String::from_utf8(bytes).ok())
        .flatten();
    text.ok_or_else(|| Problem::new("onlicode.notText", name()))
}

/// Guarda sin dejar nunca el archivo a medias.
///
/// # Errors
/// `onlicode.openFailed` si está fuera del proyecto y `onlicode.saveFailed` si no se puede escribir.
pub fn write_text(root: &Path, file: &Path, content: &str) -> Result<(), Problem> {
    ensure_inside(root, file)?;
    write_atomic(file, content).map_err(|_| {
        let name = file.file_name().unwrap_or_default().to_string_lossy();
        Problem::new("onlicode.saveFailed", name)
    })
}

/// Archivos que genera la ejecución y el árbol oculta por defecto.
fn is_generated(name: &str, is_dir: bool) -> bool {
    let lower = name.to_lowercase();
    if is_dir {
        lower == "__pycache__"
    } else {
        lower.ends_with(".class") || lower.ends_with(".pyc")
    }
}

#[derive(Clone, Debug, Serialize)]
pub struct Node {
    pub name: String,
    pub path: String,
    pub dir: bool,
    pub children: Vec<Node>,
}

/// El árbol del proyecto: carpetas primero y por nombre. Las uniones se listan sin recorrerlas.
pub fn tree(root: &Path, show_generated: bool) -> Node {
    tree_capped(root, show_generated, MAX_ENTRIES, |folder| {
        fs::read_dir(folder)
    })
}

/// Recorre por niveles: el tope solo recorta lo más profundo, nunca los archivos de arriba. Al llegar a él no lista más
/// carpetas.
fn tree_capped(
    root: &Path,
    show_generated: bool,
    mut remaining: usize,
    list: impl Fn(&Path) -> io::Result<fs::ReadDir>,
) -> Node {
    let name = root.file_name().unwrap_or(root.as_os_str());
    let mut nodes = vec![Node {
        name: name.to_string_lossy().into_owned(),
        path: root.to_string_lossy().into_owned(),
        dir: true,
        children: Vec::new(),
    }];
    let mut parents = vec![0];
    // Carpetas por recorrer, con su posición en `nodes`.
    let mut pending = VecDeque::from([(0, root.to_path_buf())]);
    while remaining > 0
        && let Some((parent, folder)) = pending.pop_front()
    {
        let Ok(entries) = list(&folder) else {
            continue;
        };
        for entry in entries.filter_map(Result::ok) {
            if remaining == 0 {
                break;
            }
            let path = entry.path();
            let name = entry.file_name().to_string_lossy().into_owned();
            let kind = entry.file_type();
            let link = kind.as_ref().is_ok_and(fs::FileType::is_symlink);
            // Windows da el tipo al listar. Solo el destino de un enlace hay que preguntarlo: con miles de archivos,
            // preguntarlo todo era casi todo el tiempo.
            let dir = if link {
                path.is_dir()
            } else {
                kind.is_ok_and(|kind| kind.is_dir())
            };
            if !show_generated && is_generated(&name, dir) {
                continue;
            }
            remaining -= 1;
            parents.push(parent);
            nodes.push(Node {
                name,
                path: path.to_string_lossy().into_owned(),
                dir,
                children: Vec::new(),
            });
            if dir && !link {
                pending.push_back((nodes.len() - 1, path));
            }
        }
    }
    // De atrás hacia delante: los hijos de un nodo ya están completos cuando se cuelga de su padre.
    while nodes.len() > 1 {
        let (Some(mut node), Some(parent)) = (nodes.pop(), parents.pop()) else {
            break;
        };
        sort(&mut node.children);
        nodes[parent].children.push(node);
    }
    let mut root = nodes.swap_remove(0);
    sort(&mut root.children);
    root
}

fn sort(nodes: &mut [Node]) {
    nodes.sort_by_cached_key(|n| (!n.dir, n.name.to_lowercase(), n.name.clone()));
}

/// Cuántos archivos oculta el árbol dentro de una carpeta: se borran con ella y el usuario no los ve. Ninguno si es un
/// enlace, porque se borra sin su contenido.
pub fn hidden_files_in(folder: &Path) -> usize {
    fn count(folder: &Path, all: bool) -> usize {
        let Ok(entries) = fs::read_dir(folder) else {
            return 0;
        };
        let entries = entries.filter_map(Result::ok);
        entries
            .map(|entry| {
                let dir = entry.file_type().is_ok_and(|t| t.is_dir());
                let generated = all || is_generated(&entry.file_name().to_string_lossy(), dir);
                if dir {
                    count(&entry.path(), generated)
                } else {
                    usize::from(generated)
                }
            })
            .sum()
    }
    if folder.is_symlink() {
        return 0;
    }
    count(folder, false)
}

/// La ruta que tendría una entrada nueva, sin crearla: sirve también para avisar mientras se escribe su nombre.
///
/// # Errors
/// `name.*` si el nombre no vale o ya existe y `onlicode.openFailed` si queda fuera del proyecto. Lo de fuera no se
/// consulta: no se dice si existe.
pub fn new_target(root: &Path, folder: &Path, name: &str) -> Result<PathBuf, Problem> {
    if let Some(problem) = path_problem(name) {
        return Err(problem);
    }
    let target = folder.join(name.replace('/', "\\"));
    ensure_inside(root, &target)?;
    if target.exists() {
        return Err(Problem::new("name.exists", ""));
    }
    Ok(target)
}

/// Crea un archivo vacío, con las subcarpetas que lleve el nombre.
///
/// # Errors
/// `name.*` si el nombre no vale o ya existe, `onlicode.openFailed` si queda fuera del proyecto y
/// `onlicode.createFailed` si no se puede crear.
pub fn create_file(root: &Path, folder: &Path, name: &str) -> Result<PathBuf, Problem> {
    let target = new_target(root, folder, name)?;
    let create = || -> io::Result<()> {
        if let Some(parent) = target.parent() {
            fs::create_dir_all(parent)?;
        }
        fs::File::create_new(&target).map(drop)
    };
    create().map_err(|_| Problem::new("onlicode.createFailed", name))?;
    Ok(target)
}

/// Crea una carpeta, con las intermedias que lleve el nombre.
///
/// # Errors
/// Los de [`create_file`].
pub fn create_folder(root: &Path, folder: &Path, name: &str) -> Result<PathBuf, Problem> {
    let target = new_target(root, folder, name)?;
    fs::create_dir_all(&target).map_err(|_| Problem::new("onlicode.createFailed", name))?;
    Ok(target)
}

/// Cambia el nombre sin mover de carpeta. Cambiar solo mayúsculas es válido.
///
/// # Errors
/// `name.*` si el nombre no vale o ya existe, `onlicode.openFailed` si la ruta está fuera del proyecto y
/// `onlicode.renameFailed` si es el propio proyecto o Windows no lo permite.
pub fn rename(root: &Path, path: &Path, new_name: &str) -> Result<PathBuf, Problem> {
    let target = renamed_target(root, path, new_name)?;
    fs::rename(path, &target).map_err(|_| rename_failed(path))?;
    Ok(target)
}

fn rename_failed(path: &Path) -> Problem {
    let name = path.file_name().unwrap_or_default();
    Problem::new("onlicode.renameFailed", name.to_string_lossy())
}

/// La ruta que tendría `path` con otro nombre, sin cambiar nada: sirve también para avisar mientras se escribe.
///
/// # Errors
/// Los de [`rename`], salvo que Windows no lo permita.
pub fn renamed_target(root: &Path, path: &Path, new_name: &str) -> Result<PathBuf, Problem> {
    if let Some(problem) = name_problem(new_name) {
        return Err(problem);
    }
    ensure_inside(root, path)?;
    if project_key(&path.to_string_lossy()) == project_key(&root.to_string_lossy()) {
        return Err(rename_failed(path));
    }
    let target = path.with_file_name(new_name);
    ensure_inside(root, &target)?;
    let old = path.file_name().unwrap_or_default().to_string_lossy();
    // Cambiar solo mayúsculas es válido aunque Windows diga que el archivo ya existe.
    if new_name.to_lowercase() != old.to_lowercase() && target.exists() {
        return Err(Problem::new("name.exists", ""));
    }
    Ok(target)
}

/// Borra un archivo o una carpeta del proyecto (nunca el proyecto). Un enlace se borra sin tocar su destino.
///
/// # Errors
/// `onlicode.openFailed` si está fuera del proyecto y `onlicode.deleteFailed` si es el propio proyecto o no se puede
/// borrar.
pub fn delete(root: &Path, path: &Path) -> Result<(), Problem> {
    let name = path
        .file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .into_owned();
    let failed = || Problem::new("onlicode.deleteFailed", name.clone());
    ensure_inside(root, path)?;
    if project_key(&path.to_string_lossy()) == project_key(&root.to_string_lossy()) {
        return Err(failed());
    }
    let kind = fs::symlink_metadata(path)
        .map_err(|_| failed())?
        .file_type();
    let result = if kind.is_dir() {
        // `remove_dir_all` no sigue enlaces ni uniones.
        fs::remove_dir_all(path)
    } else {
        fs::remove_file(path).or_else(|_| fs::remove_dir(path))
    };
    result.map_err(|_| failed())
}

/// Carpeta nueva con un `Main.java`; si ya existía, se abre sin tocar lo que tenga.
///
/// # Errors
/// `name.*` si el nombre no vale y `onlicode.projectCreateFailed` si no se puede crear.
pub fn create_project(projects_root: &Path, name: &str) -> Result<PathBuf, Problem> {
    if let Some(problem) = path_problem(name) {
        return Err(problem);
    }
    let folder = projects_root.join(name.replace('/', "\\"));
    let create = || -> io::Result<()> {
        fs::create_dir_all(&folder)?;
        let main = folder.join("Main.java");
        if !main.exists() {
            fs::write(main, MAIN_JAVA)?;
        }
        Ok(())
    };
    create().map_err(|_| Problem::new("onlicode.projectCreateFailed", name))?;
    Ok(folder)
}

#[cfg(test)]
mod tests {
    use std::cell::RefCell;

    use super::*;
    use crate::testing::Folder;

    #[test]
    fn el_tope_del_arbol_recorta_lo_profundo_y_no_lo_de_arriba() {
        let root = Folder::new();
        let deep = root.join(".venv").join("lib");
        fs::create_dir_all(&deep).expect("crear las carpetas");
        for n in 0..10 {
            fs::write(deep.join(format!("m{n}.py")), "").expect("crear un módulo");
        }
        fs::write(root.join("main.py"), "").expect("crear main.py");
        let tree = tree_capped(&root, false, 4, |folder| fs::read_dir(folder));
        let names: Vec<&str> = tree.children.iter().map(|n| n.name.as_str()).collect();
        assert_eq!(names, [".venv", "main.py"]);
        assert_eq!(tree.children[0].children[0].children.len(), 1);
    }

    #[test]
    fn al_llegar_al_tope_no_se_listan_mas_carpetas() {
        let root = Folder::new();
        for n in 0..6 {
            fs::create_dir(root.join(format!("c{n}"))).expect("crear una carpeta");
        }
        let listed = |cap| {
            let folders = RefCell::new(Vec::new());
            tree_capped(&root, false, cap, |folder| {
                folders.borrow_mut().push(folder.to_path_buf());
                fs::read_dir(folder)
            });
            folders.into_inner().len()
        };
        assert_eq!(listed(3), 1);
        assert_eq!(listed(7), 7);
    }
}
