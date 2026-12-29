//! Compila con `javac --release 11` el Java que ejecuta las soluciones (`helper/`) y lo embebe: los casos con datos
//! tipados y los casos juez. El motor llama a estas clases por su nombre completo.
#![expect(
    clippy::expect_used,
    reason = "un build script no tiene a quién devolver un error: un fallo debe detener la compilación con el mensaje que indica qué falta"
)]

use std::env;
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

const SOURCES: [&str; 4] = [
    "engine/JudgeRuntime.java",
    "engine/TypedRuntime.java",
    "engine/ProblemSignature.java",
    "storage/Json.java",
];

fn main() {
    let java = Path::new("helper/codebench");
    let out = PathBuf::from(env::var_os("OUT_DIR").expect("OUT_DIR"));
    let classes = out.join("helper");
    let _ = fs::remove_dir_all(&classes);
    println!("cargo:rerun-if-env-changed=JAVA_HOME");

    let javac = env::var_os("JAVA_HOME")
        .map(|home| PathBuf::from(home).join("bin").join("javac.exe"))
        .filter(|javac| javac.is_file())
        .unwrap_or_else(|| "javac".into());
    let mut command = Command::new(javac);
    command.args(["--release", "11", "-encoding", "UTF-8", "-g:none", "-d"]);
    command.arg(&classes);
    for source in SOURCES {
        let file = java.join(source);
        println!("cargo:rerun-if-changed={}", file.display());
        command.arg(file);
    }
    let status = command
        .status()
        .expect("se necesita un JDK (javac) para compilar CodeBench");
    assert!(status.success(), "javac no pudo compilar el ayudante");

    let mut entries = String::new();
    collect(&classes, &classes, &mut entries);
    fs::write(
        out.join("helper.rs"),
        format!("/// Ruta dentro del classpath y contenido de cada clase.\npub const HELPER_CLASSES: &[(&str, &[u8])] = &[\n{entries}];\n"),
    )
    .expect("helper.rs");
}

fn collect(root: &Path, folder: &Path, entries: &mut String) {
    let mut paths: Vec<PathBuf> = fs::read_dir(folder)
        .expect("clases del ayudante")
        .map(|entry| entry.expect("clase").path())
        .collect();
    paths.sort();
    for path in paths {
        if path.is_dir() {
            collect(root, &path, entries);
            continue;
        }
        let name = path.strip_prefix(root).expect("dentro de la salida");
        let name = name.to_string_lossy().replace('\\', "/");
        entries.push_str(&format!(
            "    ({name:?}, include_bytes!({:?})),\n",
            path.display().to_string()
        ));
    }
}
