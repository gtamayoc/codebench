#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Fichas de ejercicio y datos tipados contra los fixtures que escribió la app Java.

mod common;

use codebench_core::engine::Language;
use codebench_core::i18n::Texts;
use codebench_core::json::{self, Value};
use codebench_core::judge::{Judge, JudgeCase, Reference};
use codebench_core::limits::detect;
use codebench_core::problem::{Signature, TestCase};
use codebench_core::problem_file::{self, FetchError};
use codebench_core::session::Session;
use codebench_core::typed;
use common::fixtures::{cases, fixture, text};
use common::temp::Temp;

fn signature(value: &serde_json::Value) -> Signature {
    Signature::from_json(&json::parse(&value.to_string()).unwrap()).unwrap()
}

#[test]
fn importar_y_exportar_da_lo_mismo_que_java() {
    for case in cases("problems.json", "imports") {
        let input = text(&case["input"]);
        let imported = problem_file::import(input);
        match (case["error"].as_str(), imported) {
            (None, Ok(imported)) => {
                let session = imported.session;
                assert_eq!(
                    problem_file::export(&session),
                    text(&case["exported"]),
                    "{input}"
                );
                assert_eq!(session.notes, "");
                assert!(
                    session.cases.iter().all(|c| c.example && c.id != "i"),
                    "{input}"
                );
            }
            // Un error interno de Java no tiene un mensaje que igualar.
            (Some("NullPointerException" | "ClassCastException"), Err(_)) => {}
            (Some(expected), Err(error)) => assert_eq!(error.to_string(), expected, "{input}"),
            (expected, got) => panic!("{input}: {expected:?} frente a {got:?}"),
        }
    }
}

#[test]
fn los_enlaces_de_leetcode_se_normalizan_como_en_java() {
    for case in cases("problems.json", "urls") {
        let url = text(&case["url"]);
        let canonical = problem_file::canonical_leetcode(url).ok();
        assert_eq!(canonical.as_deref(), case["canonical"].as_str(), "{url}");
    }
    assert!(problem_file::is_leetcode("https://LeetCode.com/otra/cosa"));
    assert!(!problem_file::is_leetcode("https://leetcode.com.example/x"));
}

#[test]
fn una_ficha_o_un_enlace_no_validos_se_explican_en_el_idioma_de_la_interfaz() {
    let (spanish, english) = (Texts::new("es"), Texts::new("en"));
    for (ficha, expected) in [
        (
            "[]",
            "The file is not a CodeBench problem file, or it is from another version.",
        ),
        (
            r#"{"formatVersion":1,"title":" "}"#,
            "The title is missing.",
        ),
        (
            r#"{"formatVersion":1,"title":"T","language":"RUBY"}"#,
            "The language is unknown.",
        ),
    ] {
        let error = problem_file::import(ficha).unwrap_err();
        assert_eq!(error.message(english), expected);
        assert_eq!(error.message(spanish), error.to_string());
        assert_ne!(error.message(spanish), expected);
    }
    for (url, expected) in [
        (
            "http://leetcode.com/problems/two-sum/",
            "Type the HTTPS link of a LeetCode problem.",
        ),
        (
            "https://leetcode.com/explore/",
            "The link is from LeetCode, but not from a problem.",
        ),
    ] {
        let error = problem_file::canonical_leetcode(url).unwrap_err();
        assert_eq!(english.get(error.text_key()), expected);
        assert_eq!(spanish.get(error.text_key()), error.to_string());
        assert_ne!(error.to_string(), expected);
    }
}

#[test]
fn las_entradas_tipadas_se_leen_como_en_java() {
    for case in cases("typed.json", "arguments") {
        let input = text(&case["input"]);
        let signature = signature(&case["signature"]);
        let result =
            typed::arguments(&signature, input).map(|values| json::write(&Value::Array(values)));
        match case["error"].as_str() {
            Some(error) => assert_eq!(result.unwrap_err().to_string(), error, "{input}"),
            None => assert_eq!(result.unwrap(), text(&case["arguments"]), "{input}"),
        }
        let Some(expected) = case["fields"].as_array() else {
            continue;
        };
        let fields = typed::fields_of(input);
        let pairs: Vec<(&str, &str)> = fields.iter().map(|(n, v)| (&n[..], &v[..])).collect();
        let wanted: Vec<(&str, &str)> = expected
            .iter()
            .map(|f| (text(&f["name"]), text(&f["value"])))
            .collect();
        assert_eq!(pairs, wanted, "{input}");
        assert_eq!(
            typed::input_of(&fields),
            text(&case["inputOfFields"]),
            "{input}"
        );
    }
}

#[test]
fn los_resultados_se_comparan_como_en_java() {
    for case in cases("typed.json", "equal") {
        let parse = |key: &str| json::parse(text(&case[key])).unwrap();
        let kind = common::java::kind(text(&case["type"]));
        let result = typed::equal(&parse("actual"), &parse("expected"), kind);
        assert_eq!(result.ok(), case["equal"].as_bool(), "{case}");
    }
}

#[test]
fn una_respuesta_remota_solo_se_acepta_si_es_una_ficha() {
    let ficha = r#"{"formatVersion":1,"title":"T","examples":[]}"#;
    let read = |status, kind: &str, body: &str| problem_file::read_response(status, kind, body);
    assert_eq!(
        read(200, "application/json", ficha).unwrap().session.name,
        "T"
    );
    assert_eq!(read(302, "", ficha).unwrap_err(), FetchError::Http(302));
    assert_eq!(
        read(200, "text/html; charset=utf-8", ficha).unwrap_err(),
        FetchError::Html
    );
    assert_eq!(
        read(200, "text/plain", " \n<!doctype html>").unwrap_err(),
        FetchError::Html
    );
    let other = r#"{"formatVersion":2,"title":"T","examples":[]}"#;
    assert_eq!(read(200, "", other).unwrap_err(), FetchError::Incompatible);
    assert!(matches!(
        read(200, "", "{").unwrap_err(),
        FetchError::Invalid(_)
    ));
}

#[test]
fn una_ficha_con_ejemplos_en_codigo_no_se_acepta_de_un_enlace() {
    let signature = r#"{"names":["n"],"types":["int"],"returns":"int","observedArgument":-1}"#;
    let ficha = |example: &str| {
        format!(
            r#"{{"formatVersion":1,"title":"T","method":"f","signature":{signature},"examples":[{{"name":"d","input":"n = 1","expected":"1","data":true}},{example}]}}"#
        )
    };
    let read = |ficha: &str| problem_file::read_response(200, "application/json", ficha);
    // Sin `data`, el ejemplo es una expresión: se compila tal cual.
    for example in [
        r#"{"name":"e","input":"System.exit(1)","expected":"1"}"#,
        r#"{"name":"e","input":"System.exit(1)","expected":"1","data":false}"#,
    ] {
        let ficha = ficha(example);
        assert_eq!(read(&ficha).unwrap_err(), FetchError::Code, "{example}");
        // De un archivo sí se lee, para que la interfaz lo enseñe y pregunte: la app exporta fichas así.
        let cases = problem_file::import(&ficha).unwrap().session.cases;
        assert_eq!(
            cases.iter().map(|c| c.data).collect::<Vec<_>>(),
            [true, false]
        );
    }
    let data = ficha(r#"{"name":"e","input":"n = 2","expected":"2","data":true}"#);
    assert_eq!(read(&data).unwrap().session.cases.len(), 2);
}

#[test]
fn solo_se_descarga_por_https_sin_credenciales() {
    for url in [
        "http://example.com/ficha.json",
        "https://usuario:clave@example.com/ficha.json",
        "file:///C:/ficha.json",
        "example.com",
        "https://",
    ] {
        assert_eq!(
            problem_file::fetch(url).unwrap_err(),
            FetchError::InvalidUrl,
            "{url}"
        );
    }
    // Sin nadie escuchando: error de red, sin salir del equipo.
    assert!(matches!(
        problem_file::fetch("https://127.0.0.1:1/ficha.json").unwrap_err(),
        FetchError::Network(_)
    ));
}

#[test]
fn una_ficha_se_escribe_entera() {
    let temp = Temp::new();
    let target = temp.0.join("ficha.codebench.json");
    problem_file::write(&target, "{}\n").unwrap();
    assert_eq!(std::fs::read_to_string(target).unwrap(), "{}\n");
}

fn shared() -> (Session, Judge) {
    let signature = Signature::parse("nums: int[]\n-> int", "")
        .unwrap()
        .unwrap();
    let mut session = Session::blank("Suma");
    session.constraints = "1 <= nums.length <= 50".into();
    session.notes = "mis notas".into();
    session.cases.push(TestCase {
        data: true,
        ..TestCase::new("propio", "nums = [7]", "7")
    });
    let judge = Judge {
        format_version: 1,
        time_limit_ms: 3_000,
        limits: detect(&signature, &session.constraints),
        seed: 9,
        reference: Some(Reference {
            language: Language::Java,
            code: "class Solution { /* secreta */ }".into(),
        }),
        fingerprint: String::new(),
        cases: vec![
            JudgeCase {
                input: "nums = [1,2]".into(),
                expected: Some("3".into()),
            },
            JudgeCase {
                input: "nums = [4]".into(),
                expected: None,
            },
        ],
    };
    session.signature = Some(signature);
    (session, judge)
}

#[test]
fn los_casos_juez_viajan_en_la_ficha_sin_la_referencia() {
    let (session, judge) = shared();
    let text = problem_file::export_with_judge(&session, &judge).unwrap();
    for private in ["secreta", "mis notas", "propio", "reference", "seed"] {
        assert!(!text.contains(private), "{private}");
    }
    assert!(text.contains("\"formatVersion\": 1"));
    let imported = problem_file::import(&text).unwrap();
    let got = imported.judge.unwrap();
    assert_eq!((got.time_limit_ms, &got.limits), (3_000, &judge.limits));
    assert_eq!((got.cases, got.reference), (judge.cases, None));
    // Se puede enviar en cuanto se crea la sesión.
    let created = &imported.session;
    let fresh = Judge {
        fingerprint: got.fingerprint,
        ..shared().1
    };
    assert!(!fresh.is_outdated(created.signature.as_ref(), &created.constraints));
    // Sin la clave, la ficha es la de siempre.
    assert!(
        problem_file::import(&problem_file::export(&session))
            .unwrap()
            .judge
            .is_none()
    );
}

#[test]
fn una_ficha_con_un_caso_juez_no_valido_se_rechaza_entera() {
    let (session, judge) = shared();
    let error = |change: &dyn Fn(&mut Session, &mut Judge)| {
        let (mut session, mut judge) = (session.clone(), judge.clone());
        change(&mut session, &mut judge);
        let text = problem_file::export_with_judge(&session, &judge).unwrap();
        problem_file::import(&text).unwrap_err().to_string()
    };
    let message = error(&|_, j| j.cases[1].input = "nums = [\"x\"]".into());
    assert!(message.starts_with("Caso juez 2: "), "{message}");
    let message = error(&|_, j| j.cases[0].expected = Some("[1]".into()));
    assert!(message.contains("Caso juez 1"), "{message}");
    assert_eq!(error(&|_, j| j.cases.clear()), "judge: cases");
    assert_eq!(error(&|_, j| j.time_limit_ms = 20), "judge: timeLimitMs");
    assert_eq!(
        error(&|_, j| j.limits[0].name = "otro".into()),
        "judge: limits (otro)"
    );
    assert!(error(&|s, _| s.signature = None).contains("firma"));
}

#[test]
fn la_ficha_que_exporta_java_se_importa_y_se_exporta_igual() {
    let written = fixture("data/problem.codebench.json");
    let imported = problem_file::import(&written).unwrap();
    assert_eq!(imported.judge, None);
    assert_eq!(problem_file::export(&imported.session), written);
}
