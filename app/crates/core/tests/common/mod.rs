#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Utilidades de las pruebas de datos. Cada archivo de pruebas usa solo una parte.

#![expect(
    dead_code,
    reason = "cada archivo de pruebas compila este módulo entero y usa solo una parte; cada binario deja piezas sin usar"
)]

use std::env;
use std::fs;
use std::path::{Path, PathBuf};

use codebench_core::engine::{Engine, Environment, Language};
use codebench_core::i18n::Texts;
use codebench_core::log::Log;
use codebench_core::problem::{ParamKind, Signature};
use codebench_core::store::SessionStore;
use codebench_core::tools::{self, Jdk, Kotlinc, SystemEnv};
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
        let _ = fs::remove_dir_all(&self.0);
    }
}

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

pub fn jdk() -> Jdk {
    tools::find_jdks(&SystemEnv::current(), &[])
        .into_iter()
        .next()
        .expect("estas pruebas necesitan un JDK en el PATH o en JAVA_HOME")
}

/// JDK 17 o posterior para el compilador de Kotlin. Las pruebas de Kotlin no pueden correr sin él.
pub fn kotlin_compiler() -> Jdk {
    tools::kotlin_compiler(&tools::find_jdks(&SystemEnv::current(), &[]))
        .cloned()
        .expect("estas pruebas de Kotlin necesitan un JDK 17 o posterior en el PATH o en JAVA_HOME")
}

pub fn engine_in(temp: &Temp) -> Engine {
    Engine::new(temp.0.join("runs"), Texts::new("es"), Log::new(&temp.0))
}

pub fn java_env(jdk: &Jdk) -> Environment<'_> {
    Environment {
        language: Language::Java,
        jdk: Some(jdk),
        kotlinc: None,
        kotlin_compiler: None,
    }
}

/// `KOTLIN_HOME` armado con los JAR de `lib/` de la app Java.
pub fn kotlin_home(temp: &Temp) -> Kotlinc {
    let lib = Path::new(env!("CARGO_MANIFEST_DIR")).join("../../../lib");
    let target = temp.0.join("kotlinc/lib");
    fs::create_dir_all(&target).unwrap();
    for entry in fs::read_dir(lib).expect("lib/ con los JAR: tools/restore-lib.ps1") {
        let path = entry.unwrap().path();
        let name = path.file_name().unwrap().to_string_lossy().into_owned();
        let renamed = ["kotlin-compiler", "kotlin-stdlib"]
            .iter()
            .find(|base| name.starts_with(&format!("{base}-2")))
            .map_or(name.clone(), |base| format!("{base}.jar"));
        fs::copy(&path, target.join(renamed)).unwrap();
    }
    Kotlinc::at(&temp.0.join("kotlinc")).expect("compilador de Kotlin")
}

pub fn signature(names: &[&str], types: &[&str], returns: &str, observed: i32) -> Signature {
    Signature {
        names: names.iter().map(|name| (*name).to_owned()).collect(),
        types: types.iter().map(|name| kind(name)).collect(),
        returns: (returns != "void").then(|| kind(returns)),
        observed_argument: observed,
    }
}

pub fn kind(name: &str) -> ParamKind {
    ParamKind::from_name(name).unwrap_or_else(|| panic!("tipo desconocido: {name}"))
}
