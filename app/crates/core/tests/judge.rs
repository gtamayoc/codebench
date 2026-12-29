#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! El archivo de casos juez: ida y vuelta, daños y borrado.

mod common;

use codebench_core::engine::Language;
use codebench_core::judge::{self, Judge, JudgeCase, JudgeStore, Reference};
use codebench_core::limits;
use codebench_core::log::Log;
use codebench_core::problem::Signature;
use common::temp::Temp;

fn store(temp: &Temp) -> JudgeStore {
    JudgeStore::new(&temp.workspace(), Log::new(&temp.0))
}

fn signature() -> Signature {
    Signature::parse("nums: int[]\n-> int", "")
        .unwrap()
        .unwrap()
}

fn sample() -> Judge {
    let signature = signature();
    Judge {
        format_version: judge::FORMAT,
        time_limit_ms: judge::DEFAULT_TIME_LIMIT_MS,
        limits: limits::detect(&signature, "1 <= nums.length <= 9"),
        seed: 7,
        reference: Some(Reference {
            language: Language::Kotlin,
            code: "class Solution { /* ñ \" \\ */ }".into(),
        }),
        fingerprint: judge::fingerprint(&signature, "1 <= nums.length <= 9").unwrap(),
        cases: vec![
            JudgeCase {
                input: "nums = [1,2]".into(),
                expected: Some("3".into()),
            },
            JudgeCase {
                input: "nums = [9]".into(),
                expected: None,
            },
        ],
    }
}

#[test]
fn se_guarda_y_se_lee_igual() {
    let temp = Temp::new();
    let store = store(&temp);
    assert_eq!(store.load("uno"), None);
    let judge = sample();
    store.save("uno", &judge).unwrap();
    assert_eq!(store.load("uno"), Some(judge.clone()));
    assert_eq!(judge.timing_only(), 1);
    assert!(temp.workspace().join("judge/uno.json").is_file());
    store.delete("uno").unwrap();
    store.delete("uno").unwrap();
    assert_eq!(store.load("uno"), None);
    assert_eq!(temp.log(), "");
}

#[test]
fn un_archivo_danado_se_registra_y_se_conserva() {
    let temp = Temp::new();
    for text in ["{ no", r#"{"formatVersion":99,"timeLimitMs":1,"cases":[]}"#] {
        temp.write("judge/malo.json", text);
        assert_eq!(store(&temp).load("malo"), None);
        assert_eq!(temp.read("judge/malo.json"), text);
        assert!(temp.log().contains("malo"), "{}", temp.log());
    }
}

/// Con 0 ms todo envío agotaría el tiempo, y nadie sabría por qué.
#[test]
fn un_limite_de_tiempo_imposible_se_corrige_y_se_registra() {
    let temp = Temp::new();
    for time in [
        0,
        judge::MIN_TIME_LIMIT_MS - 1,
        judge::MAX_TIME_LIMIT_MS + 1,
    ] {
        let wrong = Judge {
            time_limit_ms: time,
            ..sample()
        };
        store(&temp).save("raro", &wrong).unwrap();
        let loaded = store(&temp).load("raro").unwrap();
        assert_eq!(loaded, sample());
        assert!(temp.log().contains(&format!("{time} ms")), "{}", temp.log());
    }
}

#[test]
fn los_extremos_del_limite_de_tiempo_se_respetan() {
    let temp = Temp::new();
    for time in [judge::MIN_TIME_LIMIT_MS, judge::MAX_TIME_LIMIT_MS] {
        let judge = Judge {
            time_limit_ms: time,
            ..sample()
        };
        store(&temp).save("justo", &judge).unwrap();
        assert_eq!(store(&temp).load("justo").unwrap().time_limit_ms, time);
    }
    assert_eq!(temp.log(), "");
}

#[test]
fn un_id_no_puede_salir_de_la_carpeta() {
    let temp = Temp::new();
    let store = store(&temp);
    for id in ["", "..", "../fuera", "a\\b", "C:x"] {
        assert!(store.save(id, &sample()).is_err(), "{id}");
        assert!(store.delete(id).is_err(), "{id}");
        assert_eq!(store.load(id), None);
    }
}

#[test]
fn caduca_al_cambiar_la_firma_o_los_limites_del_enunciado() {
    let judge = sample();
    let same = signature();
    assert!(!judge.is_outdated(Some(&same), "- `1 <= nums.length <= 9`\nUna nota nueva."));
    assert!(judge.is_outdated(Some(&same), "1 <= nums.length <= 10"));
    assert!(judge.is_outdated(None, "1 <= nums.length <= 9"));
    let other = Signature::parse("nums: int[]\n-> boolean", "").unwrap();
    assert!(judge.is_outdated(other.as_ref(), "1 <= nums.length <= 9"));
}

#[test]
fn un_juez_sin_huella_se_da_por_anticuado() {
    let judge = Judge {
        fingerprint: String::new(),
        ..sample()
    };
    assert!(judge.is_outdated(Some(&signature()), "1 <= nums.length <= 9"));
}
