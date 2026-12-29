#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Estado de OnliCode e historial contra los fixtures que escribió la app Java.

mod common;

use std::fs;

use codebench_core::history::{Execution, History};
use codebench_core::log::Log;
use codebench_core::onli_state::{OnliCodeState, PanelPrefs, project_key};
use common::fixtures::{cases, fixture, text};
use common::temp::Temp;
use rusqlite::Connection;

fn load(temp: &Temp) -> OnliCodeState {
    OnliCodeState::load(&temp.workspace(), Log::new(&temp.0))
}

#[test]
fn el_estado_de_java_se_reescribe_sin_cambios() {
    let temp = Temp::new();
    temp.write("onlicode-state.json", &fixture("data/onlicode-state.json"));
    let state = load(&temp);
    assert_eq!(state.recent_projects().len(), 10);
    assert_eq!(state.recent_projects()[0].name, "p5");
    state.save().unwrap();
    assert_eq!(
        temp.read("onlicode-state.json"),
        fixture("data/onlicode-state.json")
    );
    assert_eq!(temp.log(), "");
}

/// Las mismas operaciones con las que se creó el fixture dan el mismo archivo.
#[test]
fn las_mismas_operaciones_dan_el_mismo_archivo_que_java() {
    let temp = Temp::new();
    let mut state = load(&temp);
    state.set_last_mode("onlicode");
    state.last_project_path = Some(r"C:\Proyectos\Demo".into());
    state.active_file = Some(r"C:\Proyectos\Demo\Main.java".into());
    state.cursor_position = 1234;
    state.notes_light = true;
    state.notes_view_font = Some("Segoe UI".into());
    for i in 1..=12 {
        state.add_recent_project(&format!("p{i}"), &format!(r"C:\Proyectos\p{i}"));
    }
    state.add_recent_project("p5", r"C:\Proyectos\p5");
    state.panel_prefs(r"C:\Proyectos\Demo").notes = true;
    state.panel_prefs(r"C:\Proyectos\Otro").explorer = false;
    state.panel_prefs(r"C:\PROYECTOS\demo\.\").console = true;
    state.save().unwrap();
    assert_eq!(
        temp.read("onlicode-state.json"),
        fixture("data/onlicode-state.json")
    );
}

#[test]
fn los_estados_antiguos_o_danados_se_tratan_como_en_java() {
    for case in cases("compatibility.json", "onlicode") {
        let temp = Temp::new();
        temp.write("onlicode-state.json", text(&case["input"]));
        load(&temp).save().unwrap();
        assert_eq!(
            temp.read("onlicode-state.json"),
            text(&case["rewritten"]),
            "{}",
            case["input"]
        );
    }
}

#[test]
fn la_clave_de_un_proyecto_es_la_de_java() {
    for case in cases("onlicode.json", "projectKeys") {
        let path = text(&case["path"]);
        assert_eq!(project_key(path), text(&case["key"]), "{path}");
    }
}

#[test]
fn se_recuerdan_los_paneles_de_los_50_ultimos_proyectos() {
    let all: serde_json::Value = serde_json::from_str(&fixture("onlicode.json")).unwrap();
    let temp = Temp::new();
    let mut state = load(&temp);
    for path in all["lru"]["opened"].as_array().unwrap() {
        state.panel_prefs(text(path));
    }
    state.save().unwrap();
    assert_eq!(temp.read("onlicode-state.json"), text(&all["lru"]["saved"]));
}

/// Las tres ejecuciones que guarda `history.json`.
fn record_samples(history: &History) {
    let special = "comillas \" barra \\ / tab\t cr\r lf\n ctrl\u{1}\u{8}\u{c} ñ á 😀 \u{2028}";
    let summary = format!("Ejecución correcta {special}");
    history.record(&Execution {
        session_id: "s1",
        kind: "RUN",
        status: "OK",
        summary: Some(&summary),
        compile_ms: Some(512.5),
        run_ms: Some(1.25),
        jvm_ms: Some(80.0),
        heap_used_bytes: Some(1024),
        heap_max_bytes: Some(268_435_456),
        jvm_used_bytes: Some(4096),
    });
    history.record(&Execution {
        session_id: "s1",
        kind: "TEST",
        status: "TIMEOUT",
        ..Execution::default()
    });
    history.record(&Execution {
        session_id: "s2",
        kind: "TEST",
        status: "FAILED",
        summary: Some(""),
        compile_ms: Some(0.0),
        run_ms: Some(-1.0),
        jvm_ms: Some(0.0),
        heap_used_bytes: Some(0),
        heap_max_bytes: Some(-1),
        jvm_used_bytes: Some(i64::MAX),
    });
}

#[test]
fn el_historial_tiene_el_esquema_y_las_filas_de_java() {
    let expected: serde_json::Value = serde_json::from_str(&fixture("history.json")).unwrap();
    let temp = Temp::new();
    let history = History::open(&temp.workspace(), Log::new(&temp.0)).unwrap();
    record_samples(&history);
    assert_eq!(history.count("s1"), 2);
    assert_eq!(history.count("nadie"), 0);

    let connection = Connection::open(temp.workspace().join("history.db")).unwrap();
    let one =
        |query: &str| -> String { connection.query_row(query, [], |row| row.get(0)).unwrap() };
    assert_eq!(
        one("SELECT sql FROM sqlite_master WHERE name='executions'"),
        text(&expected["schema"])
    );
    assert_eq!(one("PRAGMA journal_mode"), text(&expected["journalMode"]));
    let columns = "id, session_id, kind, status, summary, compile_ms, run_ms, jvm_ms, heap_used_bytes, \
                   heap_max_bytes, jvm_used_bytes";
    let quoted: Vec<String> = columns.split(", ").map(|c| format!("quote({c})")).collect();
    let mut statement = connection
        .prepare(&format!(
            "SELECT {} FROM executions ORDER BY id",
            quoted.join(", ")
        ))
        .unwrap();
    let rows: Vec<Vec<String>> = statement
        .query_map([], |row| (0..quoted.len()).map(|i| row.get(i)).collect())
        .unwrap()
        .collect::<Result<_, _>>()
        .unwrap();
    assert_eq!(serde_json::json!(rows), expected["rows"]);
    let dated: i64 = connection
        .query_row(
            "SELECT COUNT(*) FROM executions WHERE created_at > 1700000000000",
            [],
            |row| row.get(0),
        )
        .unwrap();
    assert_eq!(dated, 3);
    assert_eq!(temp.log(), "");
}

#[test]
fn reabrir_el_historial_conserva_los_registros() {
    let temp = Temp::new();
    let open = || History::open(&temp.workspace(), Log::new(&temp.0)).unwrap();
    record_samples(&open());
    assert_eq!(open().count("s1"), 2);
}

#[test]
fn si_la_base_no_abre_no_hay_historial() {
    let temp = Temp::new();
    temp.write(
        "history.db",
        "esto no es una base de datos SQLite, ni se le parece",
    );
    assert!(History::open(&temp.workspace(), Log::new(&temp.0)).is_none());
    assert!(temp.log().contains("ERROR Historial no disponible"));
    // El archivo dañado no se toca.
    assert_eq!(
        temp.read("history.db"),
        "esto no es una base de datos SQLite, ni se le parece"
    );

    let other = Temp::new();
    fs::create_dir_all(other.workspace().join("history.db")).unwrap();
    assert!(History::open(&other.workspace(), Log::new(&other.0)).is_none());
}

#[test]
fn un_proyecto_reciente_mal_escrito_no_borra_los_demas() {
    let temp = Temp::new();
    temp.write(
        "onlicode-state.json",
        r#"{"recentProjects":[{"name":5,"path":"C:/mal"},{"name":"bien","path":"C:/bien"}]}"#,
    );
    let names: Vec<String> = load(&temp)
        .recent_projects()
        .iter()
        .map(|p| p.name.clone())
        .collect();
    assert_eq!(names, ["bien"]);
}

#[test]
fn una_carpeta_no_aparece_dos_veces_en_recientes_por_como_se_escribe() {
    let temp = Temp::new();
    let paths = |state: &OnliCodeState| -> Vec<String> {
        let recent = state.recent_projects().iter();
        recent.map(|recent| recent.path.clone()).collect()
    };
    let mut state = load(&temp);
    for path in [r"C:\P", r"C:\Otra", r"c:\p\", "C:/x/../P"] {
        state.add_recent_project("p", path);
    }
    assert_eq!(paths(&state), ["C:/x/../P", r"C:\Otra"]);

    // Un archivo que ya los tenía repetidos: se queda el más reciente.
    temp.write(
        "onlicode-state.json",
        r#"{"recentProjects": [{"name": "p", "path": "c:/p"}, {"name": "o", "path": "C:/Otra"}, {"name": "p", "path": "C:\\P"}]}"#,
    );
    assert_eq!(paths(&load(&temp)), ["c:/p", "C:/Otra"]);
}

#[test]
fn los_paneles_viajan_a_la_interfaz_con_sus_nombres() {
    let prefs = PanelPrefs {
        explorer: false,
        notes: true,
        console: false,
        format_bar: true,
        show_generated: true,
    };
    let sent = serde_json::to_value(prefs).unwrap();
    let expected = serde_json::json!({
        "explorer": false, "notes": true, "console": false, "formatBar": true, "showGenerated": true
    });
    assert_eq!(sent, expected);
    assert_eq!(serde_json::from_value::<PanelPrefs>(sent).unwrap(), prefs);
}
