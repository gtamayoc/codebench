//! El JDK y Kotlin reales, y firmas para probar con ellos.

use std::fs;
use std::path::Path;

use codebench_core::engine::{Engine, Environment, Language};
use codebench_core::i18n::Texts;
use codebench_core::log::Log;
use codebench_core::problem::{ParamKind, Signature};
use codebench_core::tools::{self, Jdk, Kotlinc, SystemEnv};

use super::temp::Temp;

/// El JDK con el que se compilan y ejecutan las pruebas.
pub fn jdk() -> Jdk {
    tools::find_jdks(&SystemEnv::current(), &[])
        .into_iter()
        .next()
        .expect("estas pruebas necesitan un JDK 11 o posterior en el PATH o en JAVA_HOME (app/README.md)")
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
    for entry in fs::read_dir(lib).expect("faltan los JAR de lib/: ejecuta tools\\restore-lib.ps1")
    {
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
