//! Los fixtures que escribe `tools/GoldenDump.java`.

use std::fs;
use std::path::Path;

pub fn fixture(path: &str) -> String {
    let file = Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("tests/fixtures")
        .join(path);
    fs::read_to_string(&file).unwrap_or_else(|e| panic!("{}: {e}", file.display()))
}

pub fn cases(file: &str, key: &str) -> Vec<serde_json::Value> {
    let all: serde_json::Value = serde_json::from_str(&fixture(file)).unwrap();
    all[key].as_array().unwrap().clone()
}

pub fn text(value: &serde_json::Value) -> &str {
    value.as_str().unwrap()
}
