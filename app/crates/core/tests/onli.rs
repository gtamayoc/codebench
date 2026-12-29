#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Ejecutar en OnliCode (con el JDK y el Python instalados), archivos del proyecto y notas.

mod common;

use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::time::Duration;

use codebench_core::i18n::Texts;
use codebench_core::log::Log;
use codebench_core::onli_run::{Event, FileLanguage, Outcome, Runner, Status};
use codebench_core::process::{Cancel, Stream};
use codebench_core::project;
use codebench_core::tools::SystemEnv;
use codebench_core::{notes_store, project::Problem};
use common::temp::Temp;

fn run(
    file: &Path,
    timeout: Duration,
    cancel: &Cancel,
) -> (Outcome, String, String, Vec<&'static str>) {
    let log = Log::new(file.parent().unwrap());
    let runner = Runner::new(SystemEnv::current(), Texts::new("es"), log).with_timeout(timeout);
    let (mut out, mut err, mut phases) = (String::new(), String::new(), Vec::new());
    let outcome = runner.run(file, cancel, |event| match event {
        Event::Compiling => phases.push("compila"),
        Event::Running => phases.push("ejecuta"),
        Event::Output(Stream::Stdout, text) => out += text,
        Event::Output(Stream::Stderr, text) => err += text,
    });
    (outcome, out, err, phases)
}

fn write(temp: &Temp, name: &str, content: &str) -> PathBuf {
    let file = temp.0.join(name);
    fs::write(&file, content).unwrap();
    file
}

const LONG: Duration = Duration::from_secs(20);

#[test]
fn java_compila_junto_al_fuente_sin_tocarlo() {
    let temp = Temp::new();
    write(
        &temp,
        "Ayuda.java",
        "public class Ayuda { static String saludo() { return \"año\"; } }",
    );
    let source = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(new ArrayList<>(List.of(Ayuda.saludo())));\n    }\n}\n";
    let main = write(&temp, "Main.java", source);
    // La otra clase se compila sola: `javac` la encuentra en la carpeta del proyecto.
    let (outcome, out, _, phases) = run(&main, LONG, &Cancel::default());
    assert_eq!(outcome.status, Status::Ok, "{outcome:?}");
    assert_eq!(out.trim(), "[año]");
    assert_eq!(phases, ["compila", "ejecuta"]);
    assert!(temp.0.join("Main.class").is_file());
    assert_eq!(fs::read_to_string(&main).unwrap(), source);
}

#[test]
fn java_informa_de_la_compilacion_y_del_codigo_de_salida() {
    let temp = Temp::new();
    let bad = write(
        &temp,
        "Mal.java",
        "public class Mal { void f() { int x = \"a\"; } }",
    );
    let (outcome, ..) = run(&bad, LONG, &Cancel::default());
    assert_eq!(outcome.status, Status::CompileError);
    assert!(
        outcome.message.contains("Mal.java:1: error"),
        "{}",
        outcome.message
    );
    let exit = write(
        &temp,
        "Sale.java",
        "public class Sale { public static void main(String[] a) { System.err.println(\"ñ\"); System.exit(7); } }",
    );
    let (outcome, _, err, _) = run(&exit, LONG, &Cancel::default());
    assert_eq!(
        (outcome.status, outcome.exit_code),
        (Status::RuntimeError, 7)
    );
    assert_eq!(err.trim(), "ñ");
}

#[test]
fn python_se_ejecuta_y_escribe_en_utf8() {
    let temp = Temp::new();
    let hello = write(&temp, "hola.py", "print('año')\n");
    let (outcome, out, ..) = run(&hello, LONG, &Cancel::default());
    assert_ne!(
        outcome.status,
        Status::NoRuntime,
        "esta prueba necesita Python en el PATH"
    );
    assert_eq!((outcome.status, out.trim()), (Status::Ok, "año"));
}

/// Un programa de Python que no termina.
fn endless(temp: &Temp) -> PathBuf {
    let source = "import time\nprint('empieza')\nwhile True: time.sleep(1)\n";
    write(temp, "bucle.py", source)
}

#[test]
fn un_programa_que_no_termina_agota_el_tiempo_y_conserva_lo_escrito() {
    let temp = Temp::new();
    let (outcome, out, ..) = run(&endless(&temp), Duration::from_secs(5), &Cancel::default());
    assert_eq!(outcome.status, Status::Timeout);
    assert_eq!(out.trim(), "empieza");
}

#[test]
fn la_salida_llega_en_vivo_y_se_puede_detener() {
    let temp = Temp::new();
    let runner = Runner::new(SystemEnv::current(), Texts::new("es"), Log::new(&temp.0));
    let cancel = Cancel::default();
    // Se detiene al ver lo primero que escribe: si no llegara en vivo, agotaría el tiempo.
    let outcome = runner
        .with_timeout(LONG)
        .run(&endless(&temp), &cancel, |event| {
            if let Event::Output(..) = event {
                cancel.cancel();
            }
        });
    assert_eq!(outcome.status, Status::Stopped);
}

/// Quien la recibe decide cuánta conserva.
#[test]
fn la_salida_abundante_llega_entera() {
    let temp = Temp::new();
    let many = write(&temp, "mucho.py", "for _ in range(3000): print('x' * 99)\n");
    let (outcome, out, ..) = run(&many, LONG, &Cancel::default());
    assert_eq!(outcome.status, Status::Ok);
    assert_eq!(out.lines().count(), 3000);
}

#[test]
fn sin_interprete_no_hay_ejecucion() {
    let temp = Temp::new();
    let runner = Runner::new(SystemEnv::default(), Texts::new("es"), Log::new(&temp.0));
    for name in ["Main.java", "a.py", "nota.txt"] {
        let file = write(&temp, name, "x");
        let outcome = runner.run(&file, &Cancel::default(), |_| {});
        assert_eq!(outcome.status, Status::NoRuntime, "{name}");
    }
    assert_eq!(
        FileLanguage::from_file_name("A.PY"),
        Some(FileLanguage::Python)
    );
}

#[test]
fn los_nombres_se_validan_como_en_windows() {
    let key = |name: &str| project::path_problem(name).map(|p| (p.key, p.arg));
    assert_eq!(key("util/Datos.java"), None);
    assert_eq!(key("a?.java"), Some(("name.forbidden", "?".into())));
    assert_eq!(key("../x"), Some(("name.ending", String::new())));
    assert_eq!(key("fin."), Some(("name.ending", String::new())));
    assert_eq!(key("Nul.txt"), Some(("name.reserved", "NUL".into())));
    assert_eq!(key("com1"), Some(("name.reserved", "COM1".into())));
    assert_eq!(key("com10"), None);
    assert_eq!(key("a//b"), Some(("name.ending", String::new())));
}

#[test]
fn el_aviso_mientras_se_escribe_un_nombre_es_el_de_crearlo() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let outside = temp.0.join("fuera");
    fs::create_dir(&outside).unwrap();
    fs::write(outside.join("secreto.txt"), "").unwrap();
    let key = |folder: &Path, name: &str| {
        let target = project::new_target(&root, folder, name);
        target.err().map(|problem| problem.key)
    };
    assert_eq!(key(&root, ""), Some("name.ending"));
    assert_eq!(key(&root, "..\\x"), Some("name.ending"));
    assert_eq!(key(&root, "Main.java"), Some("name.exists"));
    assert_eq!(key(&root, "util/Nuevo.java"), None);
    // Fuera del proyecto no se dice si existe.
    assert_eq!(key(&outside, "secreto.txt"), Some("onlicode.openFailed"));
    assert_eq!(key(&outside, "otro.txt"), Some("onlicode.openFailed"));
}

#[test]
fn el_aviso_mientras_se_renombra_es_el_de_renombrarlo() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let file = project::create_file(&root, &root, "Datos.java").unwrap();
    let outside = temp.0.join("secreto.txt");
    fs::write(&outside, "").unwrap();
    let key = |path: &Path, name: &str| {
        let target = project::renamed_target(&root, path, name);
        target.err().map(|problem| problem.key)
    };
    assert_eq!(key(&file, ""), Some("name.ending"));
    assert_eq!(key(&file, "..\\x"), Some("name.forbidden"));
    assert_eq!(key(&file, "Main.java"), Some("name.exists"));
    assert_eq!(key(&file, "datos.java"), None, "solo cambia mayúsculas");
    assert_eq!(key(&outside, "demo"), Some("onlicode.openFailed"));
    assert_eq!(key(&root, "otro"), Some("onlicode.renameFailed"));
    assert!(file.is_file(), "avisar no cambia nada");
}

#[test]
fn un_proyecto_nuevo_trae_un_main_y_volver_a_crearlo_no_lo_pisa() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let main = root.join("Main.java");
    let written = fs::read_to_string(&main).unwrap();
    assert!(written.contains("Hello, World!"), "{written}");
    fs::write(&main, "// mío").unwrap();
    project::create_project(&temp.0, "demo").unwrap();
    assert_eq!(fs::read_to_string(&main).unwrap(), "// mío");
}

#[test]
fn crear_un_archivo_crea_sus_carpetas_y_no_pisa_otro() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let file = project::create_file(&root, &root, "util/Datos.java").unwrap();
    assert!(file.is_file());
    let again = project::create_file(&root, &root, "util/Datos.java");
    assert_eq!(
        again,
        Err(Problem {
            key: "name.exists",
            arg: String::new()
        })
    );
}

#[test]
fn renombrar_admite_cambiar_solo_mayusculas_y_no_mueve_de_carpeta() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let file = project::create_file(&root, &root, "Datos.java").unwrap();
    let renamed = project::rename(&root, &file, "datos.java").unwrap();
    assert!(renamed.ends_with("datos.java") && renamed.is_file());
    let key = |path: &Path, name: &str| project::rename(&root, path, name).unwrap_err().key;
    assert_eq!(key(&renamed, "a/b"), "name.forbidden");
    assert_eq!(key(&root, "otro"), "onlicode.renameFailed");
}

#[test]
fn borrar_quita_archivos_y_carpetas() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let file = project::create_file(&root, &root, "Datos.java").unwrap();
    let folder = project::create_folder(&root, &root, "vacía").unwrap();
    project::delete(&root, &folder).unwrap();
    project::delete(&root, &file).unwrap();
    assert!(!file.exists() && !folder.exists());
}

/// Una unión de carpetas: no necesita privilegios, al contrario que un enlace simbólico.
fn junction(link: &Path, target: &Path) {
    let status = Command::new("cmd")
        .args(["/c", "mklink", "/J"])
        .args([link, target])
        .output()
        .unwrap()
        .status;
    assert!(status.success(), "mklink /J {}", link.display());
}

#[test]
fn no_se_lee_fuera_del_proyecto_a_traves_de_un_enlace() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let outside = temp.0.join("fuera");
    fs::create_dir_all(&outside).unwrap();
    fs::write(outside.join("a.md"), "secreto").unwrap();
    let notes = root.join("notes");
    junction(&notes, &outside);
    let note = notes_store::extra_files(&root).unwrap().remove(0);
    let error = project::read_text(&root, &note).unwrap_err();
    assert_eq!(error.key, "onlicode.openFailed");
    assert!(notes_store::create(&root, "nueva", "x").is_err());
    assert_eq!(fs::read_dir(&outside).unwrap().count(), 1);

    // El enlace es del proyecto; lo que hay en él, no.
    assert_eq!(project::ensure_inside(&root, &notes), Ok(()));
    assert!(project::ensure_target_inside(&root, &notes).is_err());
    assert_eq!(project::hidden_files_in(&notes), 0);

    // Uno que no sale del proyecto se puede leer, y uno roto no da acceso a nada.
    let inner = root.join("dentro");
    junction(&inner, &root);
    assert!(project::read_text(&root, &inner.join("Main.java")).is_ok());
    assert_eq!(project::ensure_target_inside(&root, &inner), Ok(()));
    assert!(project::read_text(&root, &root.join("no-existe.txt")).is_err());
}

/// `cargo test --test onli -- --ignored`, como administrador o con el modo de desarrollador de Windows.
#[test]
#[ignore = "necesita permiso para crear enlaces simbólicos"]
fn un_enlace_a_un_archivo_de_fuera_no_se_lee_y_se_borra_solo_el_enlace() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let secret = temp.0.join("secreto.txt");
    fs::write(&secret, "no tocar").unwrap();
    let link = root.join("enlace.txt");
    std::os::windows::fs::symlink_file(&secret, &link)
        .expect("Windows no deja crear enlaces simbólicos: activa el modo de desarrollador");
    assert_eq!(
        project::read_text(&root, &link).unwrap_err().key,
        "onlicode.openFailed"
    );
    project::delete(&root, &link).unwrap();
    assert_eq!(fs::read_to_string(&secret).unwrap(), "no tocar");
}

#[test]
fn nada_sale_de_la_carpeta_del_proyecto() {
    let temp = Temp::new();
    let root = project::create_project(&temp.0, "demo").unwrap();
    let outside = temp.0.join("fuera");
    fs::create_dir_all(&outside).unwrap();
    let secret = outside.join("secreto.txt");
    fs::write(&secret, "no tocar").unwrap();
    for target in [
        secret.clone(),
        root.join("..").join("fuera").join("secreto.txt"),
        temp.0.clone(),
    ] {
        assert!(project::delete(&root, &target).is_err(), "{target:?}");
        assert!(
            project::write_text(&root, &target, "pisado").is_err(),
            "{target:?}"
        );
    }
    assert!(project::delete(&root, &root).is_err());
    assert!(project::create_file(&root, &outside, "x.txt").is_err());

    // Una unión de carpetas dentro del proyecto que apunta fuera.
    let link = root.join("enlace");
    junction(&link, &outside);
    assert!(project::write_text(&root, &link.join("secreto.txt"), "pisado").is_err());
    assert!(project::delete(&root, &link.join("secreto.txt")).is_err());
    let tree = project::tree(&root, false);
    let node = tree.children.iter().find(|n| n.name == "enlace").unwrap();
    assert!(node.dir && node.children.is_empty(), "no se recorre");
    // Borrar la unión no toca su destino.
    project::delete(&root, &link).unwrap();
    assert!(!link.exists());
    assert_eq!(fs::read_to_string(&secret).unwrap(), "no tocar");
}

#[test]
fn el_arbol_oculta_los_generados_y_cuenta_lo_oculto() {
    let temp = Temp::new();
    let root = temp.0.join("p");
    fs::create_dir_all(root.join("b").join("__pycache__")).unwrap();
    for file in [
        "Z.java",
        "a.txt",
        "A.class",
        "b/x.pyc",
        "b/__pycache__/m.cpython.pyc",
        "b/__pycache__/otro",
    ] {
        fs::write(root.join(file), "").unwrap();
    }
    let names = |show| -> Vec<String> {
        project::tree(&root, show)
            .children
            .iter()
            .map(|n| n.name.clone())
            .collect()
    };
    assert_eq!(names(false), ["b", "a.txt", "Z.java"]);
    assert_eq!(names(true), ["b", "A.class", "a.txt", "Z.java"]);
    assert_eq!(project::hidden_files_in(&root), 4);
}

#[test]
fn solo_se_abre_texto_utf8_de_hasta_2_mib() {
    let temp = Temp::new();
    let file = temp.0.join("f");
    fs::write(&file, "año").unwrap();
    assert_eq!(project::read_text(&temp.0, &file).unwrap(), "año");
    for bytes in [vec![b'a', 0, b'b'], vec![0xFF, 0xFE]] {
        fs::write(&file, bytes).unwrap();
        assert_eq!(
            project::read_text(&temp.0, &file).unwrap_err().key,
            "onlicode.notText"
        );
    }
    fs::write(&file, vec![b'a'; project::MAX_FILE_BYTES as usize + 1]).unwrap();
    assert_eq!(
        project::read_text(&temp.0, &file).unwrap_err().key,
        "onlicode.fileTooBig"
    );
}

#[test]
fn las_notas_conservan_las_mayusculas_del_disco() {
    let temp = Temp::new();
    let root = temp.0.clone();
    fs::create_dir(root.join("Notes")).unwrap();
    fs::write(root.join("Notes").join("a.md"), "").unwrap();
    fs::write(root.join("Notes.MD"), "").unwrap();
    assert_eq!(notes_store::root_file(&root), root.join("Notes.MD"));
    let extra = notes_store::extra_files(&root).unwrap();
    assert_eq!(
        extra[0].as_os_str(),
        root.join("Notes").join("a.md").as_os_str()
    );
}

#[test]
fn las_notas_no_se_crean_al_leer_ni_se_pisan() {
    let temp = Temp::new();
    let root = temp.0.clone();
    assert!(notes_store::extra_files(&root).unwrap().is_empty());
    assert!(!root.join("notes").exists() && !notes_store::root_file(&root).exists());
    let first = notes_store::create(&root, "idea", "uno").unwrap();
    let second = notes_store::create(&root, "idea", "dos").unwrap();
    assert!(second.ends_with("idea-2.md"));
    assert_eq!(fs::read_to_string(&first).unwrap(), "uno");
    fs::write(root.join("notes").join("Alfa.md"), "").unwrap();
    fs::write(root.join("notes").join("no.txt"), "").unwrap();
    let names: Vec<String> = notes_store::extra_files(&root)
        .unwrap()
        .iter()
        .map(|p| p.file_name().unwrap().to_string_lossy().into_owned())
        .collect();
    assert_eq!(names, ["Alfa.md", "idea-2.md", "idea.md"]);
    assert!(notes_store::is_note(&root, &first));
    // El nombre no lleva a otra carpeta.
    for bad in ["../fuera", r"..\fuera", "a/b", "", "nul", "x:y"] {
        let error = notes_store::create(&root, bad, "no").unwrap_err();
        assert_eq!(error.kind(), std::io::ErrorKind::InvalidInput, "{bad}");
    }
    assert!(!root.join("fuera.md").exists());
    assert!(!notes_store::is_note(
        &root,
        &root.join("notes").join("no.txt")
    ));
    assert!(
        !notes_store::is_note(&root, &notes_store::root_file(&root)),
        "aún no existe"
    );
}
