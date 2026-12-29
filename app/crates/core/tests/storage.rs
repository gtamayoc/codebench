#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! La capa de datos contra los fixtures que escribió la app Java.

mod common;

use std::env;
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

use codebench_core::config::Settings;
use codebench_core::data_dir::DataDir;
use codebench_core::history::{Execution, History};
use codebench_core::json::{self, Object, Value};
use codebench_core::log::Log;
use codebench_core::onli_state::OnliCodeState;
use codebench_core::problem::Signature;
use codebench_core::session::Session;
use codebench_core::store::{SessionStore, State};
use common::fixtures::{cases, fixture, text};
use common::temp::Temp;

const SESSIONS: [&str; 3] = [
    "00000000-0000-4000-8000-000000000001",
    "00000000-0000-4000-8000-000000000002",
    "00000000-0000-4000-8000-000000000003",
];

#[test]
fn las_sesiones_de_java_se_reescriben_sin_cambios() {
    let temp = Temp::new();
    for id in SESSIONS {
        temp.write(
            &format!("sessions/{id}.json"),
            &fixture(&format!("data/sessions/{id}.json")),
        );
    }
    let store = temp.store();
    let sessions = store.list();
    // De la más reciente a la más antigua.
    let ids: Vec<&str> = sessions.iter().map(|s| s.id.as_str()).collect();
    assert_eq!(ids, SESSIONS);
    for session in &sessions {
        store.save(session).unwrap();
        let path = format!("sessions/{}.json", session.id);
        assert_eq!(temp.read(&path), fixture(&format!("data/{path}")));
        let left = std::fs::read_dir(temp.workspace().join("sessions"))
            .unwrap()
            .filter_map(Result::ok)
            .any(|entry| entry.path().extension().is_some_and(|e| e == "tmp"));
        assert!(!left, "quedó un temporal");
    }
    let full = store.load(SESSIONS[0]).unwrap();
    assert_eq!(full.versions.len(), 2);
    assert_eq!(full.cases.len(), 2);
    assert!(full.signature.is_some());
    assert_eq!(temp.log(), "");
}

#[test]
fn el_estado_y_los_ajustes_de_java_se_reescriben_sin_cambios() {
    let temp = Temp::new();
    temp.write("state.json", &fixture("data/state.json"));
    temp.write("config.json", &fixture("data/config.json"));
    let store = temp.store();
    let state = store.read_state();
    assert_eq!(
        state,
        State {
            clean_exit: false,
            last_session_id: Some(SESSIONS[0].into())
        }
    );
    store.write_state(&state).unwrap();
    assert_eq!(temp.read("state.json"), fixture("data/state.json"));

    let log = Log::new(&temp.0);
    let settings = Settings::load(&temp.workspace(), &log);
    assert_eq!(settings.language, "en");
    assert_eq!(settings.extra_jdk_folders.len(), 2);
    settings.save(&temp.workspace(), &log).unwrap();
    assert_eq!(temp.read("config.json"), fixture("data/config.json"));
}

#[test]
fn las_sesiones_antiguas_o_danadas_se_tratan_como_en_java() {
    for case in cases("compatibility.json", "sessions") {
        let input = text(&case["input"]);
        let temp = Temp::new();
        temp.write("sessions/x.json", input);
        let store = temp.store();
        match (store.load("x"), case["rewritten"].as_str()) {
            (Some(session), Some(expected)) => {
                store.save(&session).unwrap();
                assert_eq!(temp.read("sessions/x.json"), expected, "{input}");
            }
            (None, None) => assert!(temp.log().contains("x.json"), "{input}"),
            (loaded, expected) => panic!("{input}: {loaded:?} frente a {expected:?}"),
        }
    }
}

#[test]
fn los_estados_no_validos_se_leen_como_en_java() {
    for case in cases("compatibility.json", "states") {
        let temp = Temp::new();
        temp.write("state.json", text(&case["input"]));
        let expected = State {
            clean_exit: case["cleanExit"].as_bool().unwrap(),
            last_session_id: case["lastSessionId"].as_str().map(str::to_owned),
        };
        assert_eq!(temp.store().read_state(), expected, "{}", case["input"]);
    }
}

#[test]
fn los_ajustes_fuera_de_rango_se_corrigen_como_en_java() {
    for case in cases("compatibility.json", "configs") {
        let temp = Temp::new();
        temp.write("config.json", text(&case["input"]));
        let log = Log::new(&temp.0);
        let settings = Settings::load(&temp.workspace(), &log);
        settings.save(&temp.workspace(), &log).unwrap();
        assert_eq!(
            temp.read("config.json"),
            text(&case["rewritten"]),
            "{}",
            case["input"]
        );
    }
}

#[test]
fn las_carpetas_jdk_no_se_repiten() {
    let mut settings = Settings::default();
    settings.add_jdk_folder(Path::new(r"C:\Java\jdk-17"));
    settings.add_jdk_folder(Path::new(r"C:\Java\.\otro\..\jdk-17"));
    assert_eq!(settings.extra_jdk_folders, [r"C:\Java\jdk-17"]);
    settings.remove_jdk_folder(Path::new("C:/Java/jdk-17"));
    assert!(settings.extra_jdk_folders.is_empty());
}

#[test]
fn un_archivo_danado_se_omite_y_se_registra() {
    let temp = Temp::new();
    temp.write(
        &format!("sessions/{}.json", SESSIONS[1]),
        &fixture(&format!("data/sessions/{}.json", SESSIONS[1])),
    );
    temp.write("sessions/roto.json", "{\"id\":");
    assert_eq!(temp.store().list().len(), 1);
    let log = temp.log();
    assert!(
        log.contains(" ERROR Sesión dañada, se omite: roto.json\n"),
        "{log}"
    );
    // yyyy-MM-dd HH:mm:ss
    assert_eq!(log.find(" ERROR "), Some(19), "{log}");
    // El archivo dañado no se toca.
    assert_eq!(temp.read("sessions/roto.json"), "{\"id\":");
}

#[test]
fn una_sesion_con_el_id_de_otra_no_se_abre_ni_la_sustituye() {
    let temp = Temp::new();
    let own = fixture(&format!("data/sessions/{}.json", SESSIONS[0]));
    temp.write(&format!("sessions/{}.json", SESSIONS[0]), &own);
    temp.write("sessions/copia.json", &own);
    let store = temp.store();
    assert!(store.load("copia").is_none());
    let ids: Vec<String> = store.list().into_iter().map(|s| s.id).collect();
    assert_eq!(ids, [SESSIONS[0]]);
    assert!(
        temp.log().contains("se omite: copia.json"),
        "{}",
        temp.log()
    );
    assert_eq!(temp.read("sessions/copia.json"), own);
    // Windows no distingue mayúsculas en los nombres: es el mismo archivo.
    temp.write("sessions/ABC.json", &own.replace(SESSIONS[0], "abc"));
    assert!(store.load("abc").is_some());
    assert_eq!(store.list().len(), 2);
}

#[test]
fn guardar_una_sesion_que_no_era_utf8_conserva_el_original() {
    let temp = Temp::new();
    let id = SESSIONS[0];
    let path = format!("sessions/{id}.json");
    temp.write(&path, "");
    let file = temp.workspace().join(&path);
    let copy = |suffix: &str| fs::read(temp.workspace().join(format!("{path}{suffix}")));
    let mut original = fixture(&format!("data/{path}")).into_bytes();
    let name = original
        .windows(8)
        .position(|w| w == b"\"name\": ")
        .unwrap()
        + 9;
    original.insert(name, 0xF1); // «ñ» en Windows-1252
    fs::write(&file, &original).unwrap();

    let store = temp.store();
    let session = store.load(id).unwrap();
    assert!(session.name.starts_with('\u{FFFD}'), "{}", session.name);
    assert!(copy(".corrupt").is_err(), "leer no crea copias");
    store.save(&session).unwrap();
    store.save(&session).unwrap();
    assert_eq!(copy(".corrupt").unwrap(), original);
    assert!(copy(".corrupt-2").is_err());
    assert!(std::str::from_utf8(&fs::read(&file).unwrap()).is_ok());
    assert_eq!(store.list().len(), 1);
}

#[test]
fn cada_dano_distinto_de_una_sesion_tiene_una_sola_copia() {
    let temp = Temp::new();
    let store = temp.store();
    let session = Session::blank("Ejemplo");
    let file = format!("sessions/{}.json", session.id);
    temp.write(&file, "");
    let file = temp.workspace().join(file);
    let (first, second): (&[u8], &[u8]) = (b"\xF1", b"\xE1");
    for damaged in [first, second, first, second] {
        fs::write(&file, damaged).unwrap();
        store.save(&session).unwrap();
    }
    let copy = |suffix: &str| fs::read(file.with_extension(format!("json{suffix}")));
    assert_eq!(copy(".corrupt").unwrap(), first);
    assert_eq!(copy(".corrupt-2").unwrap(), second);
    assert!(copy(".corrupt-3").is_err());
}

#[test]
fn un_lenguaje_desconocido_omite_la_sesion_y_no_la_toca() {
    let temp = Temp::new();
    let path = format!("sessions/{}.json", SESSIONS[0]);
    let other = fixture(&format!("data/{path}"))
        .replace("\"language\": \"JAVA\"", "\"language\": \"SCALA\"");
    assert!(other.contains("SCALA"));
    temp.write(&path, &other);
    assert!(temp.store().list().is_empty());
    assert!(temp.log().contains("se omite"), "{}", temp.log());
    assert_eq!(temp.read(&path), other);
}

#[test]
fn un_cierre_que_no_fue_limpio_se_distingue_al_volver_a_abrir() {
    let temp = Temp::new();
    // Sin archivo, la primera vez que se abre.
    assert!(temp.store().read_state().clean_exit);
    for clean_exit in [false, true] {
        let state = State {
            clean_exit,
            last_session_id: Some("x".into()),
        };
        temp.store().write_state(&state).unwrap();
        assert_eq!(temp.store().read_state(), state);
    }
}

#[test]
fn los_restos_de_versiones_anteriores_se_toleran() {
    let temp = Temp::new();
    temp.write("sessions/state.json", "{\"cleanExit\": true}");
    temp.write("sessions/sessions/viejo.json", "{}");
    assert!(temp.store().list().is_empty());
    assert_eq!(temp.log(), "");
    assert_eq!(temp.read("sessions/state.json"), "{\"cleanExit\": true}");
}

#[test]
fn un_id_no_puede_salir_de_la_carpeta_de_sesiones() {
    let temp = Temp::new();
    temp.write("state.json", "{}");
    let store = temp.store();
    for id in [r"..\state", "../state", "C:x", "..", ""] {
        assert!(store.load(id).is_none(), "{id}");
        assert!(store.delete(id).is_err(), "{id}");
    }
    assert_eq!(temp.read("state.json"), "{}");
    assert!(store.delete("no-existe").is_ok());
}

#[test]
fn los_datos_van_junto_al_exe_si_se_puede_escribir() {
    let temp = Temp::new();
    let data = DataDir::resolve(&temp.0, None).unwrap();
    assert_eq!(data.root, temp.0);
    assert!(!data.is_fallback);
    assert_eq!(data.workspace(), temp.workspace());
    assert_eq!(fs::read_dir(&temp.0).unwrap().count(), 0);
}

/// Una carpeta en la que esta cuenta no puede crear archivos. Al soltarla se quita la regla, también si la prueba falla.
struct Locked<'a> {
    folder: &'a Path,
    user: String,
}

impl<'a> Locked<'a> {
    fn new(folder: &'a Path) -> Self {
        let user = env::var("USERNAME").expect("USERNAME: la cuenta a la que se le niega escribir");
        let locked = Self { folder, user };
        // WD: crear archivos. Los atributos de solo lectura no lo impiden en una carpeta.
        locked
            .icacls(&["/deny", &format!("{}:(WD)", locked.user)])
            .unwrap();
        locked
    }

    fn icacls(&self, arguments: &[&str]) -> Result<(), String> {
        let output = Command::new("icacls")
            .arg(self.folder)
            .args(arguments)
            .output();
        match output {
            Ok(output) if output.status.success() => Ok(()),
            failed => Err(format!(
                "icacls {} {arguments:?}: {failed:?}",
                self.folder.display()
            )),
        }
    }
}

impl Drop for Locked<'_> {
    fn drop(&mut self) {
        // Sin fallar: dentro de otro fallo cerraría el programa de pruebas.
        if let Err(error) = self.icacls(&["/remove:d", &self.user]) {
            eprintln!("la carpeta queda sin permiso de escritura: {error}");
        }
    }
}

#[test]
fn una_carpeta_bloqueada_se_desbloquea_aunque_la_prueba_falle() {
    let temp = Temp::new();
    let failed = std::panic::catch_unwind(|| {
        let _locked = Locked::new(&temp.0);
        assert!(fs::write(temp.0.join("a"), "").is_err(), "no se bloqueó");
        panic!("fallo a propósito");
    });
    let message = failed.unwrap_err();
    assert_eq!(message.downcast_ref(), Some(&"fallo a propósito"));
    fs::write(temp.0.join("a"), "").unwrap();
}

/// El camino de `main`: los demás usan carpetas de prueba.
#[test]
fn los_datos_de_este_programa_estan_en_su_carpeta() {
    let data = DataDir::for_current_exe().unwrap();
    let exe = env::current_exe().unwrap();
    assert_eq!(Some(data.root.as_path()), exe.parent());
    assert!(!data.is_fallback);
}

#[test]
fn con_la_carpeta_de_solo_lectura_los_datos_van_a_localappdata() {
    let temp = Temp::new();
    let exe = temp.0.join("programa");
    let local = temp.0.join("local");
    fs::create_dir_all(&exe).unwrap();
    let locked = Locked::new(&exe);
    let data = DataDir::resolve(&exe, Some(&local));
    drop(locked);
    let data = data.unwrap();
    assert!(data.is_fallback);
    assert_eq!(data.root, local.join("CodeBench").join("data"));
    assert!(data.root.is_dir());
}

#[test]
fn las_firmas_se_validan_con_los_mensajes_de_java() {
    for case in cases("typed.json", "signatures") {
        let written = serde_json::to_string(&case["signature"]).unwrap();
        let parsed = Signature::from_json(&json::parse(&written).unwrap());
        match case["error"].as_str() {
            Some(error) => assert_eq!(parsed.unwrap_err().to_string(), error, "{written}"),
            None => assert!(parsed.is_ok(), "{written}: {parsed:?}"),
        }
    }
}

#[test]
fn el_json_se_lee_y_se_escribe_como_en_java() {
    for case in cases("typed.json", "json") {
        let input = text(&case["text"]);
        let written = json::parse(input).ok().map(|value| json::write(&value));
        assert_eq!(written.as_deref(), case["written"].as_str(), "{input}");
    }
}

#[test]
fn un_arreglo_suelto_se_escribe_como_en_java() {
    for case in cases("typed.json", "arguments") {
        let Some(expected) = case["arguments"].as_str() else {
            continue;
        };
        let parsed = json::parse(expected).unwrap();
        assert_eq!(json::write_array(parsed.as_array().unwrap()), expected);
    }
}

#[test]
fn el_json_rechaza_un_anidamiento_desmesurado_sin_caerse() {
    assert!(json::parse(&"[".repeat(100_000)).is_err());
    assert_eq!(json::parse("\"\\ud800\"").unwrap(), Value::from("?"));
}

/// Comprobación con datos reales, sin modificarlos:
/// `CODEBENCH_WORKSPACE=<carpeta workspace> cargo test --test storage -- --ignored --nocapture`
#[test]
#[ignore = "necesita CODEBENCH_WORKSPACE"]
fn los_datos_reales_se_reescriben_sin_cambios() {
    let workspace = PathBuf::from(env::var_os("CODEBENCH_WORKSPACE").expect("CODEBENCH_WORKSPACE"));
    let temp = Temp::new();
    let mut checked = 0;
    let mut different = Vec::new();
    let mut compare = |name: &str, original: &str, rewritten: String| {
        checked += 1;
        if rewritten != original {
            different.push(name.to_owned());
        }
    };
    for entry in fs::read_dir(workspace.join("sessions")).unwrap() {
        let path = entry.unwrap().path();
        if !path.is_file()
            || path.extension().is_none_or(|e| e != "json")
            || path.ends_with("state.json")
        {
            continue;
        }
        let name = path.file_name().unwrap().to_string_lossy().into_owned();
        let original = fs::read_to_string(&path).unwrap();
        let session = json::parse(&original)
            .map_err(|e| e.to_string())
            .and_then(|value| Session::from_json(&value).map_err(|e| e.to_string()))
            .unwrap_or_else(|e| panic!("{name}: {e}"));
        compare(&name, &original, json::write(&session.to_json()));
    }
    let log = Log::new(&temp.0);
    if let Ok(original) = fs::read_to_string(workspace.join("config.json")) {
        Settings::load(&workspace, &log)
            .save(&temp.workspace(), &log)
            .unwrap();
        compare("config.json", &original, temp.read("config.json"));
    }
    if let Ok(original) = fs::read_to_string(workspace.join("state.json")) {
        let state = SessionStore::new(&workspace, log.clone()).read_state();
        temp.store().write_state(&state).unwrap();
        compare("state.json", &original, temp.read("state.json"));
    }
    if let Ok(original) = fs::read_to_string(workspace.join("onlicode-state.json")) {
        temp.write("onlicode-state.json", &original);
        OnliCodeState::load(&temp.workspace(), log.clone())
            .save()
            .unwrap();
        compare(
            "onlicode-state.json",
            &without_old_panel_keys(&original),
            temp.read("onlicode-state.json"),
        );
    }
    // El historial se abre sobre una copia: registrar no toca el real.
    if workspace.join("history.db").is_file() {
        for name in ["history.db", "history.db-wal"] {
            // El `-wal` solo está si la app Java no llegó a cerrar bien.
            if workspace.join(name).is_file() {
                fs::copy(workspace.join(name), temp.workspace().join(name)).unwrap();
            }
        }
        let history = History::open(&temp.workspace(), log).expect("historial de Java");
        let before = history.count("prueba");
        history.record(&Execution {
            session_id: "prueba",
            kind: "RUN",
            status: "OK",
            ..Execution::default()
        });
        assert_eq!(history.count("prueba"), before + 1);
        assert_eq!(temp.log(), "");
    }
    assert!(checked > 0, "no hay datos en {}", workspace.display());
    assert!(different.is_empty(), "de {checked}: {different:?}");
}

/// Antes los paneles eran globales: la app Java actual quita esas claves y añade `projectPanels` al guardar.
fn without_old_panel_keys(original: &str) -> String {
    let parsed = json::parse(original).unwrap();
    let mut state = Object::new();
    for (key, value) in parsed.as_object().unwrap().iter() {
        if !["explorerVisible", "notesVisible", "consoleVisible"].contains(&key) {
            state.insert(key, value.clone());
        }
    }
    if state.raw("projectPanels").is_none() {
        state.insert("projectPanels", Object::new());
    }
    json::write(&state.into())
}

#[test]
fn cada_configuracion_danada_se_guarda_aparte_antes_de_usar_la_predeterminada() {
    let temp = Temp::new();
    let log = Log::new(&temp.0);
    let load = |content: &str| {
        temp.write("config.json", content);
        Settings::load(&temp.workspace(), &log)
    };
    let copies = || {
        let mut names: Vec<String> = fs::read_dir(temp.workspace())
            .unwrap()
            .map(|entry| entry.unwrap().file_name().into_string().unwrap())
            .filter(|name| name.contains("corrupt"))
            .collect();
        names.sort();
        names
    };
    assert_eq!(load("{\"theme\": \"light\"}").theme, "light");
    assert!(copies().is_empty(), "una válida no se copia");

    load("{ no es json");
    load("[1]");
    load("{ no es json");
    assert_eq!(copies(), ["config.json.corrupt", "config.json.corrupt-2"]);
    assert_eq!(temp.read("config.json.corrupt"), "{ no es json");
    assert_eq!(temp.read("config.json.corrupt-2"), "[1]");
}

#[test]
fn guardar_lo_mismo_no_vuelve_a_escribir_el_archivo() {
    let temp = Temp::new();
    let state = |id: &str| State {
        clean_exit: false,
        last_session_id: Some(id.into()),
    };
    let store = temp.store();
    let file = temp.workspace().join("state.json");
    let long_ago = std::time::SystemTime::UNIX_EPOCH + std::time::Duration::from_secs(1_000_000);
    store.write_state(&state("a")).unwrap();
    fs::File::options()
        .write(true)
        .open(&file)
        .unwrap()
        .set_modified(long_ago)
        .unwrap();
    store.write_state(&state("a")).unwrap();
    assert_eq!(file.metadata().unwrap().modified().unwrap(), long_ago);
    store.write_state(&state("b")).unwrap();
    assert_ne!(file.metadata().unwrap().modified().unwrap(), long_ago);
    assert_eq!(store.read_state(), state("b"));
}
