#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Enviar: un veredicto por cada forma de fallar, el primer fallo y la cancelación.

mod common;

use std::time::{Duration, Instant};

use codebench_core::engine::submit::{Submission, Verdict};
use codebench_core::engine::{Environment, Language};
use codebench_core::judge::{self, Judge, JudgeCase};
use codebench_core::process::Cancel;
use common::java::{engine_in, java_env, jdk, kotlin_compiler, kotlin_home, signature};
use common::temp::Temp;

/// `f(nums)` suma: casos con 1, 2, 3… elementos iguales a 1.
fn sums(count: usize) -> Judge {
    let case = |n: usize| JudgeCase {
        input: format!("nums = [{}]", vec!["1"; n].join(",")),
        expected: Some(n.to_string()),
    };
    Judge {
        format_version: judge::FORMAT,
        time_limit_ms: 1_000,
        limits: Vec::new(),
        seed: 1,
        reference: None,
        fingerprint: String::new(),
        cases: (1..=count).map(case).collect(),
    }
}

fn submit_with(env: Environment, source: &str, judge: &Judge) -> Submission {
    let temp = Temp::new();
    let one = signature(&["nums"], &["int[]"], "int", -1);
    let mut seen = Vec::new();
    let result = engine_in(&temp).submit(
        source,
        "Solution",
        "f",
        &one,
        judge,
        env,
        &Cancel::default(),
        |done| seen.push(done),
    );
    assert_eq!(seen, (1..=result.passed).collect::<Vec<_>>());
    result
}

fn submit(body: &str, judge: &Judge) -> Submission {
    let source = format!("class Solution {{\n int f(int[] nums) {{\n{body}\n }}\n}}");
    submit_with(java_env(&jdk()), &source, judge)
}

const SUM: &str = "int s = 0; for (int n : nums) s += n;";

#[test]
fn aceptado_con_145_casos_en_un_solo_proceso() {
    let mut judge = sums(145);
    judge.cases[144].expected = None;
    let result = submit(&format!("{SUM} return s;"), &judge);
    assert_eq!(result.verdict, Verdict::Accepted, "{result:?}");
    assert_eq!(
        (result.passed, result.total, result.timing_only),
        (145, 145, 1)
    );
    assert_eq!((result.launches, result.failed), (1, None));
    assert!(result.slowest_nanos > 0 && result.total_nanos >= result.slowest_nanos);
    assert!(result.heap_used_bytes > 0 && result.compile_nanos > 0);
}

#[test]
fn cada_fallo_tiene_su_veredicto_y_para_en_el_primero() {
    let judge = sums(20);
    let when = |body: &str| submit(&format!("{SUM} if (s == 8) {{ {body} }} return s;"), &judge);
    let check = |result: &Submission, verdict| {
        assert_eq!(result.verdict, verdict, "{result:?}");
        assert_eq!((result.passed, result.total), (7, 20));
        let failed = result.failed.as_ref().unwrap();
        assert_eq!((failed.index, failed.expected.as_deref()), (7, Some("8")));
        assert_eq!(failed.input, judge.cases[7].input);
        failed.actual.clone()
    };
    let wrong = when("return -8;");
    assert_eq!(check(&wrong, Verdict::WrongAnswer).as_deref(), Some("-8"));
    let slow = when("while (true) {}");
    assert_eq!(check(&slow, Verdict::TimeLimit), None);
    assert!(slow.slowest_nanos >= 1_000_000_000);
    let big =
        when("long[][] all = new long[100][]; for (int i = 0; ; i++) all[i] = new long[1 << 22];");
    check(&big, Verdict::MemoryLimit);
    let thrown = when("throw new IllegalArgumentException(\"ocho\");");
    check(&thrown, Verdict::RuntimeError);
    assert!(thrown.message.contains("ocho"), "{}", thrown.message);
}

#[test]
fn un_error_de_compilacion_no_prueba_nada() {
    let result = submit("return s;", &sums(3));
    assert_eq!(result.verdict, Verdict::CompileError);
    assert_eq!((result.passed, result.total, result.launches), (0, 3, 0));
    assert_eq!(result.diagnostics[0].line, 3, "{}", result.message);
    assert_eq!(result.failed, None);
}

#[test]
fn detener_no_da_veredicto() {
    let temp = Temp::new();
    let one = signature(&["nums"], &["int[]"], "int", -1);
    let cancel = Cancel::default();
    let stop = cancel.clone();
    let mut judge = sums(5);
    judge.time_limit_ms = 15_000;
    let start = Instant::now();
    let jdk = jdk();
    let source =
        "class Solution { int f(int[] nums) { while (nums.length == 3) {} return nums.length; } }";
    let result = engine_in(&temp).submit(
        source,
        "Solution",
        "f",
        &one,
        &judge,
        java_env(&jdk),
        &cancel,
        |done| {
            if done == 2 {
                stop.cancel();
            }
        },
    );
    assert_eq!((result.verdict, result.failed), (Verdict::Stopped, None));
    assert!(start.elapsed() < Duration::from_secs(12));
}

#[test]
fn kotlin_recibe_los_mismos_veredictos() {
    let temp = Temp::new();
    let kotlinc = kotlin_home(&temp);
    let compiler = kotlin_compiler();
    let jdk = jdk();
    let env = Environment {
        language: Language::Kotlin,
        jdk: Some(&jdk),
        kotlinc: Some(&kotlinc),
        kotlin_compiler: Some(&compiler),
    };
    let good = submit_with(
        env,
        "class Solution { fun f(nums: IntArray): Int = nums.sum() }",
        &sums(30),
    );
    assert_eq!(
        (good.verdict, good.passed),
        (Verdict::Accepted, 30),
        "{good:?}"
    );
    let bad = submit_with(
        env,
        "class Solution { fun f(nums: IntArray): Int = minOf(nums.sum(), 9) }",
        &sums(30),
    );
    assert_eq!((bad.verdict, bad.passed), (Verdict::WrongAnswer, 9));
}

/// La solución comparte carpeta con el archivo de resultados y puede escribir en él, a propósito o por error.
#[test]
fn un_resultado_que_no_toca_no_da_veredicto_ni_detiene_la_app() {
    let judge = sums(3);
    let line = |text: &str| {
        format!(
            "try (var out = new java.io.FileOutputStream(\"results-1.txt\", true)) {{ \
             out.write(\"{text}\\n\".getBytes()); }} catch (java.io.IOException e) {{}} \
             try {{ Thread.sleep(300); }} catch (InterruptedException e) {{}} {SUM} return s;"
        )
    };
    // Uno que no existe, y dos veces el primero.
    for forged in [r"99\tOK\t1\t1\t1", r"0\tOK\t1\t1\t1\n0\tOK\t1\t1\t1"] {
        let result = submit(&line(forged), &judge);
        assert_eq!(result.verdict, Verdict::InternalError, "{result:?}");
        assert_eq!(result.message, "Error interno: Resultado ilegible");
        assert_eq!(result.failed, None);
    }
}

/// Los nombres de los parámetros son etiquetas de los datos: no llegan al código que se compila.
#[test]
fn un_parametro_con_nombre_de_palabra_reservada_no_impide_compilar() {
    let temp = Temp::new();
    let mut judge = sums(1);
    judge.cases = vec![JudgeCase {
        input: "class = [1,2], int = 3, public = 4".into(),
        expected: Some("10".into()),
    }];
    let result = engine_in(&temp).submit(
        "class Solution { int f(int[] a, int b, int c) { return a[0] + a[1] + b + c; } }",
        "Solution",
        "f",
        &signature(
            &["class", "int", "public"],
            &["int[]", "int", "int"],
            "int",
            -1,
        ),
        &judge,
        java_env(&jdk()),
        &Cancel::default(),
        |_| {},
    );
    assert_eq!(result.verdict, Verdict::Accepted, "{result:?}");
}
