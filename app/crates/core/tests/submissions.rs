#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Los envíos guardados: orden, tope, daños y borrado.

mod common;

use codebench_core::engine::Language;
use codebench_core::engine::submit::Verdict;
use codebench_core::log::Log;
use codebench_core::submissions::{Entry, KEPT, SubmissionStore};
use common::temp::Temp;

fn entry(at: i64) -> Entry {
    Entry {
        at,
        language: Language::Java,
        verdict: Verdict::WrongAnswer,
        passed: 87,
        total: 145,
        slowest_nanos: 1_500_000,
        heap_used_bytes: -1,
        code: format!("// ñ {at}"),
    }
}

#[test]
fn se_guardan_los_mas_recientes_primero_y_con_tope() {
    let temp = Temp::new();
    let store = SubmissionStore::new(&temp.workspace(), Log::new(&temp.0));
    assert_eq!(store.list("s"), []);
    for at in 0..KEPT as i64 + 5 {
        store.add("s", entry(at)).unwrap();
    }
    let kept = store.list("s");
    assert_eq!(kept.len(), KEPT);
    assert_eq!(kept[0], entry(54));
    assert_eq!(kept[KEPT - 1], entry(5));
    store.delete("s").unwrap();
    assert_eq!(store.list("s"), []);
    assert!(store.add("../s", entry(1)).is_err());
}

/// Cada comando de la app crea su propio almacén: el bloqueo no puede ser de cada uno.
#[test]
fn los_envios_simultaneos_no_se_pierden() {
    const THREADS: i64 = 8;
    const EACH: i64 = 5;
    let temp = Temp::new();
    let store = || SubmissionStore::new(&temp.workspace(), Log::new(&temp.0));
    std::thread::scope(|scope| {
        for thread in 0..THREADS {
            scope.spawn(move || {
                for i in 0..EACH {
                    store().add("s", entry(thread * EACH + i)).unwrap();
                }
            });
        }
    });
    let mut kept: Vec<i64> = store().list("s").iter().map(|entry| entry.at).collect();
    kept.sort_unstable();
    assert_eq!(kept, (0..THREADS * EACH).collect::<Vec<_>>());
}

#[test]
fn un_archivo_danado_se_aparta_y_los_envios_siguientes_se_guardan() {
    let temp = Temp::new();
    let store = SubmissionStore::new(&temp.workspace(), Log::new(&temp.0));
    temp.write("submissions/s.json", "[{]");
    assert_eq!(store.list("s"), []);
    assert_eq!(temp.read("submissions/s.json"), "[{]", "leer no lo cambia");
    store.add("s", entry(1)).unwrap();
    store.add("s", entry(2)).unwrap();
    assert_eq!(store.list("s"), [entry(2), entry(1)]);
    assert_eq!(temp.read("submissions/s.json.corrupt"), "[{]");
    assert!(temp.log().contains("Envíos dañados, se apartan: s"));
}

/// Un archivo que no se puede leer no está dañado: puede tener los envíos enteros.
#[test]
fn si_no_se_pueden_leer_los_envios_no_se_tocan() {
    use std::os::windows::fs::OpenOptionsExt as _;
    let temp = Temp::new();
    let store = SubmissionStore::new(&temp.workspace(), Log::new(&temp.0));
    store.add("s", entry(1)).unwrap();
    let file = temp.workspace().join("submissions/s.json");
    let alone = std::fs::OpenOptions::new()
        .read(true)
        .share_mode(0)
        .open(&file)
        .unwrap();
    assert!(store.add("s", entry(2)).is_err());
    drop(alone);
    assert_eq!(store.list("s"), [entry(1)]);
    assert!(!temp.workspace().join("submissions/s.json.corrupt").exists());
}
