#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Los fixtures los escribe `tools/GoldenDump.java`; aquí se comprueba que llegan enteros.

use std::collections::BTreeSet;
use std::fs;
use std::path::{Path, PathBuf};

use serde_json::Value;

fn read_json(path: &Path) -> Value {
    let text = fs::read_to_string(path).unwrap_or_else(|e| panic!("{}: {e}", path.display()));
    serde_json::from_str(&text).unwrap_or_else(|e| panic!("{}: {e}", path.display()))
}

fn json_files(dir: &Path, found: &mut Vec<PathBuf>) {
    for entry in fs::read_dir(dir).expect("carpeta de fixtures") {
        let path = entry.expect("entrada").path();
        if path.is_dir() {
            json_files(&path, found);
        } else if path.extension().is_some_and(|e| e == "json") {
            found.push(path);
        }
    }
}

/// Archivos que deja `tools/GoldenDump.java`. Si cambia, algún archivo ha dejado de escribirse o sobra.
const FIXTURES: usize = 21;
/// Textos de la app Java en cada idioma. Si cambia sin haber tocado los textos, la copia no está entera.
const JAVA_TEXTS: usize = 463;

#[test]
fn todos_los_fixtures_son_json_valido() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures");
    let mut files = Vec::new();
    json_files(&root, &mut files);
    assert_eq!(files.len(), FIXTURES, "{files:?}");
    for file in files {
        read_json(&file);
    }
}

#[test]
fn el_readme_dice_quien_lee_cada_fixture() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures");
    let readme = fs::read_to_string(root.join("README.md")).expect("README.md");
    for entry in fs::read_dir(&root).expect("carpeta de fixtures") {
        let path = entry.expect("entrada").path();
        let name = path.file_name().unwrap_or_default().to_string_lossy();
        let shown = match path.extension() {
            _ if path.is_dir() => format!("`{name}/`"),
            Some(extension) if extension == "json" => format!("`{name}`"),
            _ => continue,
        };
        assert!(readme.contains(&shown), "falta {shown}");
    }
}

#[test]
fn es_y_en_tienen_las_mismas_claves() {
    let i18n = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../i18n");
    let keys = |language: &str| -> BTreeSet<String> {
        let texts = read_json(&i18n.join(format!("{language}.json")));
        texts.as_object().expect("objeto").keys().cloned().collect()
    };
    let spanish = keys("es");
    assert_eq!(spanish, keys("en"));
    assert_eq!(spanish.len(), JAVA_TEXTS);
}
