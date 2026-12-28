#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! `java.util.Random`, generador, estadísticas y veredictos contra los fixtures de Java.

mod common;

use codebench_core::compare::{self, REPETITIONS, Row};
use codebench_core::engine::{Engine, Environment, Language, RUN_TIMEOUT, Suite};
use codebench_core::generator::{self, Kind, Random, Settings};
use codebench_core::i18n::Texts;
use codebench_core::json;
use codebench_core::problem::{Signature, TestCase};
use codebench_core::process::Cancel;
use codebench_core::tools::{self, SystemEnv};
use common::{Temp, cases, fixture, text};
use serde_json::Value;

fn all(file: &str) -> Value {
    serde_json::from_str(&fixture(file)).unwrap()
}

fn signature(value: &Value) -> Option<Signature> {
    (!value.is_null()).then(|| {
        let parsed = json::parse(&value.to_string()).unwrap();
        // Los casos no admitidos incluyen firmas sin parámetros, que no pasan `validate`.
        let map = parsed.as_object().unwrap();
        let strings = |key: &str| {
            let list = map.get(key).and_then(json::Value::as_array).unwrap();
            list.iter()
                .map(|v| v.as_str().unwrap().to_owned())
                .collect()
        };
        Signature {
            names: strings("names"),
            types: strings("types"),
            returns: map
                .get("returns")
                .and_then(json::Value::as_str)
                .unwrap()
                .into(),
            observed_argument: map
                .get("observedArgument")
                .and_then(json::Value::int_value)
                .unwrap(),
        }
    })
}

#[test]
fn random_da_la_misma_secuencia_que_java() {
    for run in all("random.json").as_array().unwrap() {
        let mut random = Random::new(run["seed"].as_i64().unwrap());
        for step in run["steps"].as_array().unwrap() {
            match text(&step["op"]) {
                "nextInt" => assert_eq!(
                    i64::from(random.next_int(step["bound"].as_i64().unwrap() as i32)),
                    step["value"].as_i64().unwrap(),
                    "{step}"
                ),
                "nextBoolean" => assert_eq!(Some(random.next_boolean()), step["value"].as_bool()),
                _ => assert_eq!(
                    random.next_double().to_bits() as i64,
                    step["bits"].as_i64().unwrap()
                ),
            }
        }
    }
}

#[test]
fn las_revisiones_los_limites_y_las_firmas_admitidas_son_los_de_java() {
    for case in cases("generator.json", "revisions") {
        assert_eq!(
            generator::revision_of(text(&case["code"])),
            text(&case["revision"])
        );
    }
    for case in cases("generator.json", "validations") {
        let int = |key: &str| case[key].as_i64().unwrap() as i32;
        let settings = Settings {
            seed: 0,
            count: int("count"),
            min_size: int("minSize"),
            max_size: int("maxSize"),
            min_value: int("minValue"),
            max_value: int("maxValue"),
            kinds: serde_json::from_value(case["kinds"].clone()).unwrap(),
        };
        assert_eq!(settings.validate().err(), case["error"].as_str(), "{case}");
    }
    for case in cases("generator.json", "supported") {
        let signature = signature(&case["signature"]);
        assert_eq!(
            generator::supports(signature.as_ref()).err(),
            case["error"].as_str(),
            "{case}"
        );
    }
}

#[test]
fn los_mismos_casos_que_java() {
    for run in cases("generator.json", "runs") {
        let mut wanted = run.clone();
        // Las opciones van en el propio objeto, con los nombres que usa `Settings`.
        let cases_wanted = wanted["cases"].take();
        let settings: Settings = serde_json::from_value(wanted).unwrap();
        let generated = generator::generate(
            &settings,
            &signature(&run["signature"]).unwrap(),
            text(&run["referenceName"]),
            text(&run["referenceCode"]),
            Texts::new(text(&run["language"])),
        )
        .unwrap();
        let cases_wanted = cases_wanted.as_array().unwrap();
        assert_eq!(generated.len(), cases_wanted.len());
        for (case, wanted) in generated.iter().zip(cases_wanted) {
            assert_eq!(case.name, text(&wanted["name"]));
            assert_eq!(
                case.input,
                text(&wanted["input"]),
                "semilla {}",
                settings.seed
            );
            assert_eq!(case.provenance, text(&wanted["provenance"]));
            assert!(case.data && !case.has_expected && case.expected.is_empty());
        }
    }
}

#[test]
fn estadisticas_formato_y_veredictos_son_los_de_java() {
    let fixtures = all("stats.json");
    let number = |value: &Value| value.as_f64().unwrap_or(f64::NAN);
    for case in fixtures["summaries"].as_array().unwrap() {
        let values: Vec<f64> = case["values"]
            .as_array()
            .unwrap()
            .iter()
            .map(number)
            .collect();
        let summary = serde_json::to_value(compare::summarize(&values)).unwrap();
        for key in ["median", "min", "max", "stddev"] {
            let (got, wanted) = (number(&summary[key]), number(&case["summary"][key]));
            // `serde_json` puede leer el fixture con un bit de diferencia.
            let close = (got - wanted).abs() <= wanted.abs() * 4.0 * f64::EPSILON;
            assert!(
                close || (got.is_nan() && wanted.is_nan()),
                "{values:?} {key}: {got} {wanted}"
            );
        }
    }
    for case in fixtures["formats"].as_array().unwrap() {
        let value = number(&case["value"]);
        assert_eq!(
            compare::format_decimal(value, 3),
            text(&case["ms"]),
            "{value}"
        );
        assert_eq!(
            compare::format_decimal(value, 2),
            text(&case["mb"]),
            "{value}"
        );
    }
    assert_eq!(compare::format_decimal(9.9996, 3), "10.000");
    for case in fixtures["verdicts"].as_array().unwrap() {
        let rows: Vec<Row> = case["rows"]
            .as_array()
            .unwrap()
            .iter()
            .map(|row| Row {
                name: String::new(),
                compiled: !row.is_null(),
                message: String::new(),
                runtime_ms: compare::summarize(&[number(&row["medianMs"])]),
                memory_mb: compare::summarize(&[number(&row["medianMb"])]),
                passed: 0,
                total: 0,
            })
            .collect();
        let verdicts = compare::verdicts(&rows, Texts::new("es"));
        assert_eq!(
            serde_json::to_value(verdicts).unwrap(),
            case["verdicts"],
            "{case}"
        );
    }
}

fn suite<'a>(source: &'a str, signature: &'a Signature, cases: &'a [TestCase]) -> Suite<'a> {
    Suite {
        source,
        class_name: "Solution",
        method: "f",
        signature: Some(signature),
        cases,
    }
}

/// Generar, calcular lo esperado con la referencia y comparar dos versiones, con el JDK real.
#[test]
fn referencia_y_comparacion_de_versiones() {
    let jdk = tools::find_jdks(&SystemEnv::current(), &[]).remove(0);
    let env = Environment {
        language: Language::Java,
        jdk: Some(&jdk),
        kotlinc: None,
        kotlin_compiler: None,
    };
    let temp = Temp::new();
    let texts = Texts::new("es");
    let engine = Engine::new(temp.0.join("runs"), texts);
    let signature = Signature {
        names: vec!["nums".into()],
        types: vec!["int[]".into()],
        returns: "int".into(),
        observed_argument: -1,
    };
    let reference =
        "class Solution { int f(int[] nums) { int s = 0; for (int n : nums) s += n; return s; } }";
    let settings = Settings {
        seed: 7,
        count: 3,
        min_size: 1,
        max_size: 5,
        min_value: -9,
        max_value: 9,
        kinds: vec![Kind::Random],
    };
    let mut cases =
        generator::generate(&settings, &signature, "Referencia", reference, texts).unwrap();
    let cancel = Cancel::default();
    let report = engine.run_all(
        &suite(reference, &signature, &cases),
        RUN_TIMEOUT,
        env,
        &cancel,
        |_| {},
    );
    assert_eq!(
        generator::fill_expected(&mut cases, &report),
        0,
        "{report:?}"
    );
    assert!(cases.iter().all(|c| c.has_expected));

    let run = |name: &str, source: &str| {
        let suite = suite(source, &signature, &cases);
        engine.compare(name, &suite, REPETITIONS, RUN_TIMEOUT, env, &cancel)
    };
    let good = run("buena", reference);
    assert_eq!(
        (good.compiled, good.passed, good.total),
        (true, 3, 3),
        "{good:?}"
    );
    assert!(good.runtime_ms.median > 0.0 && good.memory_mb.max > 0.0);
    let broken = run("rota", "class Solution { int f(int[] nums) { return x; } }");
    assert!(
        !broken.compiled && broken.message.contains("error"),
        "{broken:?}"
    );
    let verdicts = compare::verdicts(&[good, broken], texts);
    assert_eq!(
        verdicts,
        ["Más rápida · Menos memoria", "Error de compilación"]
    );
}
