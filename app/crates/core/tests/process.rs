#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Ejecución de procesos (con `cmd`) y detección de herramientas sobre carpetas simuladas.

mod common;

use std::ffi::OsString;
use std::fs;
use std::path::{Path, PathBuf};
use std::thread;
use std::time::{Duration, Instant};

use uuid::Uuid;

use codebench_core::i18n::{Arg, Texts};
use codebench_core::process::{self, Cancel, MAX_OUTPUT, Spec, Stream};
use codebench_core::tools::{self, SystemEnv};
use common::fixtures::fixture;
use common::temp::Temp;
use common::wait::wait_until;

/// Un `.bat` en la carpeta temporal, listo para ejecutar.
fn script(temp: &Temp, name: &str, lines: &str) -> Spec {
    let file = temp.0.join(name);
    fs::write(&file, format!("@echo off\r\n{lines}\r\n")).unwrap();
    let cmd = Path::new(&std::env::var("SystemRoot").unwrap())
        .join("System32")
        .join("cmd.exe");
    Spec::new(cmd, &temp.0, Duration::from_secs(20)).args([
        OsString::from("/d"),
        "/c".into(),
        file.into(),
    ])
}

fn run(spec: &Spec) -> process::Output {
    process::run(spec, &Cancel::default()).unwrap()
}

#[test]
fn recoge_salida_errores_y_codigo() {
    let temp = Temp::new();
    let output = run(&script(
        &temp,
        "ok.bat",
        "echo hola\r\necho fallo 1>&2\r\nexit /b 3",
    ));
    assert_eq!(output.exit_code, 3);
    assert_eq!(output.stdout.trim(), "hola");
    assert_eq!(output.stderr.trim(), "fallo");
    assert!(!output.timed_out && !output.cancelled && output.nanos > 0);
}

#[test]
fn la_entrada_esta_cerrada_y_la_salida_llega_por_fragmentos() {
    let temp = Temp::new();
    let spec = script(&temp, "in.bat", "set /p X=\r\necho fin");
    let mut seen = Vec::new();
    let output = process::run_streaming(&spec, &Cancel::default(), |stream, text| {
        seen.push((stream, text.to_owned()));
    })
    .unwrap();
    assert!(!output.timed_out);
    let streamed: String = seen.iter().map(|(_, text)| text.as_str()).collect();
    assert_eq!(streamed, output.stdout);
    assert!(seen.iter().all(|(stream, _)| *stream == Stream::Stdout));
}

/// Espera `seconds` sin necesitar consola ni red (`ping` y `timeout` no sirven aquí).
fn sleep(seconds: u32) -> String {
    let signal = Uuid::new_v4().simple();
    format!("@waitfor /t {seconds} cb{signal} >nul 2>&1")
}

/// `padre.bat` deja un nieto que escribe `empezado.txt` y espera a `sigue.txt` para escribir `marca.txt`.
fn with_grandchild(temp: &Temp, parent_waits: &str) -> Spec {
    let lines = [
        "@echo x>\"%~dp0empezado.txt\"",
        ":espera",
        &sleep(1),
        "@if not exist \"%~dp0sigue.txt\" goto espera",
        "@echo x>\"%~dp0marca.txt\"",
    ];
    fs::write(temp.0.join("nieto.bat"), lines.join("\r\n")).unwrap();
    script(
        temp,
        "padre.bat",
        &format!("start /b cmd /d /c \"%~dp0nieto.bat\" >nul 2>&1\r\n{parent_waits}"),
    )
}

/// Pide al nieto que siga y espera su marca, como mucho `limit`. Mira la señal cada segundo.
fn grandchild_is_alive(temp: &Temp, limit: Duration) -> bool {
    fs::write(temp.0.join("sigue.txt"), "").unwrap();
    let mark = temp.0.join("marca.txt");
    wait_until(limit, || mark.exists())
}

#[test]
fn agotar_el_tiempo_mata_tambien_a_los_nietos() {
    let temp = Temp::new();
    let mut spec = with_grandchild(&temp, &sleep(30));
    let started = temp.0.join("empezado.txt");
    // Con el equipo cargado, el nieto puede no haber arrancado cuando se agota el tiempo: entonces se le da más.
    for millis in [1_500, 5_000, 15_000] {
        spec.timeout = Duration::from_millis(millis);
        let start = Instant::now();
        let output = run(&spec);
        assert!(output.timed_out && output.exit_code == -1, "{output:?}");
        assert!(start.elapsed() < Duration::from_secs(25));
        if started.exists() {
            break;
        }
    }
    assert!(started.exists(), "no llegó a haber nieto");
    assert!(!grandchild_is_alive(&temp, Duration::from_secs(4)));
}

#[test]
fn detener_mata_el_arbol() {
    let temp = Temp::new();
    let spec = with_grandchild(&temp, &sleep(30));
    let cancel = Cancel::default();
    let started = temp.0.join("empezado.txt");
    let output = thread::scope(|scope| {
        scope.spawn(|| {
            wait_until(Duration::from_secs(10), || started.exists());
            cancel.cancel();
        });
        process::run(&spec, &cancel).unwrap()
    });
    assert!(output.cancelled && !output.timed_out, "{output:?}");
    assert!(started.exists(), "no llegó a haber nieto");
    assert!(!grandchild_is_alive(&temp, Duration::from_secs(4)));
    // Ya detenido, no arranca nada más.
    assert!(process::run(&spec, &cancel).unwrap().cancelled);
}

#[test]
fn si_termina_solo_lo_que_dejo_en_marcha_sigue() {
    let temp = Temp::new();
    // El nieto no acaba hasta que se le pide: esperarlo agotaría el tiempo.
    let output = run(&with_grandchild(&temp, "echo listo"));
    assert_eq!(output.exit_code, 0, "{output:?}");
    assert!(grandchild_is_alive(&temp, Duration::from_secs(20)));
}

/// Un servidor cierra su salida y sigue: hay que esperarlo igual, hasta su final o hasta el límite.
#[test]
fn se_espera_a_un_programa_que_cierra_su_salida_y_sigue() {
    let temp = Temp::new();
    fs::write(
        temp.0.join("Callado.java"),
        "class Callado { public static void main(String[] a) throws Exception { \
         System.out.print(\"listo\"); System.out.close(); System.err.close(); \
         Thread.sleep(Long.parseLong(a[0])); System.exit(7); } }",
    )
    .unwrap();
    let java = common::java::jdk().home.join("bin").join("java.exe");
    let mut spec = Spec::new(java, &temp.0, Duration::from_secs(20)).args(["Callado.java", "400"]);
    let output = run(&spec);
    assert_eq!((output.exit_code, output.stdout.as_str()), (7, "listo"));
    assert!(
        !output.timed_out && output.nanos > 400_000_000,
        "{output:?}"
    );

    spec.args[1] = "30000".into();
    spec.timeout = Duration::from_secs(4);
    let output = run(&spec);
    assert!(output.timed_out && output.exit_code == -1, "{output:?}");
}

#[test]
fn la_salida_se_limita_a_64_kib() {
    let temp = Temp::new();
    let line = "0123456789".repeat(10);
    let output = run(&script(
        &temp,
        "mucho.bat",
        &format!("for /L %%i in (1,1,1500) do echo {line}"),
    ));
    assert_eq!(output.exit_code, 0);
    assert!(output.stdout.ends_with("\n[output truncated]"));
    assert_eq!(
        output.stdout.len(),
        MAX_OUTPUT + "\n[output truncated]".len()
    );
}

#[test]
fn los_textos_se_formatean_como_en_java() {
    let cases: serde_json::Value = serde_json::from_str(&fixture("format.json")).unwrap();
    for case in cases.as_array().unwrap() {
        let args: Vec<Arg> = case["args"]
            .as_array()
            .unwrap()
            .iter()
            .map(|a| {
                a.as_i64()
                    .map_or_else(|| Arg::Text(a.as_str().unwrap()), Arg::Int)
            })
            .collect();
        let texts = Texts::new(case["language"].as_str().unwrap());
        let formatted = texts.format(case["key"].as_str().unwrap(), &args);
        assert_eq!(formatted, case["result"].as_str().unwrap(), "{case}");
    }
    assert_eq!(
        Texts::new("es").get("clave.que.no.existe"),
        "clave.que.no.existe"
    );
}

fn fake_jdk(root: &Path, name: &str, version: &str) -> PathBuf {
    let home = root.join(name);
    fs::create_dir_all(home.join("bin")).unwrap();
    fs::write(home.join("bin/javac.exe"), "").unwrap();
    fs::write(home.join("bin/java.exe"), "").unwrap();
    fs::write(
        home.join("release"),
        format!("JAVA_VERSION=\"{version}\"\n"),
    )
    .unwrap();
    home
}

#[test]
fn los_jdk_salen_por_path_java_home_y_carpetas_sin_repetirse() {
    let temp = Temp::new();
    let path_jdk = fake_jdk(&temp.0, "en-path", "11.0.1");
    let home_jdk = fake_jdk(&temp.0, "home", "17");
    let extra = temp.0.join("varios");
    let second = fake_jdk(&extra, "b", "21");
    let first = fake_jdk(&extra, "a", "8");
    let env = SystemEnv {
        path: format!(r"C:\nada;{}\bin\", path_jdk.display()),
        java_home: Some(home_jdk.display().to_string()),
        kotlin_home: None,
    };
    let folders = [extra.display().to_string(), path_jdk.display().to_string()];
    let jdks = tools::find_jdks(&env, &folders);
    let homes: Vec<&Path> = jdks.iter().map(|j| j.home.as_path()).collect();
    assert_eq!(
        homes,
        [&path_jdk, &home_jdk, &first, &second].map(PathBuf::as_path)
    );
    assert_eq!(jdks[0].version, "11.0.1");

    let (chosen, warned) =
        tools::pick_jdk(&jdks, Some(&home_jdk.display().to_string().to_uppercase()));
    assert_eq!((chosen.unwrap().version.as_str(), warned), ("17", false));
    let (chosen, warned) = tools::pick_jdk(&jdks, Some(r"C:\ya\no\esta"));
    assert_eq!((chosen.unwrap().version.as_str(), warned), ("11.0.1", true));
    assert_eq!(tools::pick_jdk(&[], None), (None, false));

    // OnliCode: JAVA_HOME antes que PATH.
    let (javac, _) = tools::find_onlicode_java(&env).unwrap();
    assert_eq!(javac, home_jdk.join("bin").join("javac.exe"));
}

#[test]
fn kotlinc_se_busca_en_kotlin_home_y_en_el_path() {
    let temp = Temp::new();
    let home = temp.0.join("kotlinc");
    fs::create_dir_all(home.join("lib")).unwrap();
    fs::create_dir_all(home.join("bin")).unwrap();
    fs::write(home.join("bin/kotlinc.bat"), "").unwrap();
    let mut env = SystemEnv {
        path: home.join("bin").display().to_string(),
        ..SystemEnv::default()
    };
    assert_eq!(tools::find_kotlinc(&env), None);
    fs::write(home.join("lib/kotlin-compiler.jar"), "").unwrap();
    fs::write(home.join("lib/kotlin-stdlib.jar"), "").unwrap();
    assert!(tools::find_kotlinc(&env).is_some());
    env.path = String::new();
    assert_eq!(tools::find_kotlinc(&env), None);
    env.kotlin_home = Some(home.display().to_string());
    assert!(tools::find_kotlinc(&env).is_some());
}

#[test]
fn python_se_busca_en_el_path_y_debe_responder() {
    let temp = Temp::new();
    // Un archivo que no es un programa no cuenta.
    fs::write(temp.0.join("python3.exe"), "").unwrap();
    let env = SystemEnv {
        path: temp.0.display().to_string(),
        ..SystemEnv::default()
    };
    assert_eq!(tools::find_python(&env), None);
}
