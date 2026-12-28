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

#[test]
fn todos_los_fixtures_son_json_valido() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures");
    let mut files = Vec::new();
    json_files(&root, &mut files);
    assert_eq!(files.len(), 21, "{files:?}");
    for file in files {
        read_json(&file);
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
    assert_eq!(spanish.len(), 462);
}
