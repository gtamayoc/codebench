#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! El ejemplo se puede ejecutar y enviar nada más crearlo, en Java y en Kotlin.

mod common;

use std::collections::HashSet;

use codebench_core::engine::submit::Verdict;
use codebench_core::engine::{Environment, Language};
use codebench_core::i18n::Texts;
use codebench_core::process::Cancel;
use codebench_core::sample::ready;
use codebench_core::session::sample_code;
use codebench_core::typed;
use common::{Temp, engine_in, java_env, jdk, kotlin_compiler, kotlin_home};

#[test]
fn trae_casos_validos_de_los_dos_resultados() {
    let (session, judge) = ready("Ejemplo", Texts::new("es"));
    let signature = session.signature.as_ref().unwrap();
    assert!(!judge.is_outdated(Some(signature), &session.constraints));
    assert_eq!((judge.cases.len(), judge.timing_only()), (145, 0));
    let inputs: HashSet<&str> = judge.cases.iter().map(|c| c.input.as_str()).collect();
    assert_eq!(inputs.len(), 145);
    for case in &judge.cases {
        typed::validate(signature, &case.input, case.expected.as_deref()).unwrap();
        let size = case.input.split(',').count();
        assert!((2..=1000).contains(&size), "{size}");
    }
    let yes = judge
        .cases
        .iter()
        .filter(|c| c.expected.as_deref() == Some("true"));
    let yes = yes.count();
    assert!((40..=105).contains(&yes), "{yes}");
    for case in &session.cases {
        typed::validate(signature, &case.input, Some(&case.expected)).unwrap();
    }
    assert!(session.statement.len() > 40);
    // Siempre el mismo.
    assert_eq!(judge, ready("Otro", Texts::new("en")).1);
}

#[test]
fn el_codigo_de_ejemplo_se_acepta_y_una_variante_incorrecta_no() {
    let (session, judge) = ready("Ejemplo", Texts::new("es"));
    let signature = session.signature.as_ref().unwrap();
    let temp = Temp::new();
    let jdk = jdk();
    let engine = engine_in(&temp);
    let submit = |source: &str, env| {
        let result = engine.submit(
            source,
            "Solution",
            &session.method,
            signature,
            &judge,
            env,
            &Cancel::default(),
            |_| {},
        );
        println!(
            "{:?} {}/{} en {} ms",
            result.verdict,
            result.passed,
            result.total,
            result.total_nanos / 1_000_000
        );
        result.verdict
    };
    assert_eq!(submit(&session.code, java_env(&jdk)), Verdict::Accepted);
    let unsorted = session.code.replace("Arrays.sort(arr);", "");
    assert_eq!(submit(&unsorted, java_env(&jdk)), Verdict::WrongAnswer);
    let kotlin = sample_code(Language::Kotlin);
    let kotlinc = kotlin_home(&temp);
    let compiler = kotlin_compiler();
    let env = Environment {
        language: Language::Kotlin,
        kotlinc: Some(&kotlinc),
        kotlin_compiler: Some(&compiler),
        ..java_env(&jdk)
    };
    assert_eq!(submit(kotlin, env), Verdict::Accepted);
    let unsorted = kotlin.replace("arr.sort()", "");
    assert_eq!(submit(&unsorted, env), Verdict::WrongAnswer);
}
