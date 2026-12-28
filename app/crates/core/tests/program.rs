#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Muchas entradas en un solo proceso Java: resultados, fallos, límite y reanudación.

mod common;

use std::fs;
use std::ops::ControlFlow;
use std::time::{Duration, Instant};

use codebench_core::engine::program::{Call, CallStatus, ProgramError, RunEnd};
use codebench_core::engine::{Environment, Language};
use codebench_core::json;
use codebench_core::problem::Signature;
use codebench_core::process::Cancel;
use common::{Temp, engine_in, java_env, jdk, kotlin_compiler, kotlin_home, signature};

const LIMIT: Duration = Duration::from_millis(1_000);

struct Outcome {
    calls: Vec<Call>,
    end: RunEnd,
    launches: usize,
}

impl Outcome {
    fn statuses(&self) -> Vec<CallStatus> {
        self.calls.iter().map(|c| c.status).collect()
    }

    fn answers(&self) -> Vec<String> {
        let answers = self.calls.iter().filter_map(|c| c.actual.as_ref());
        answers.map(json::write_line).collect()
    }
}

fn run_in(
    env: Environment,
    source: &str,
    method: &str,
    signature: &Signature,
    inputs: &[&str],
    keep_going: bool,
) -> Result<Outcome, ProgramError> {
    let temp = Temp::new();
    let engine = engine_in(&temp);
    let cancel = Cancel::default();
    let mut calls = Vec::new();
    let result = engine
        .program(source, "Solution", method, signature, env, &cancel)
        .and_then(|mut program| {
            let end = program.run(inputs, LIMIT, keep_going, &cancel, |call| {
                calls.push(call);
                ControlFlow::Continue(())
            })?;
            Ok((end, program.launches))
        });
    // No quedan carpetas temporales.
    let left = fs::read_dir(temp.0.join("runs")).map_or(0, Iterator::count);
    assert_eq!(left, 0);
    let (end, launches) = result?;
    let indexes: Vec<usize> = calls.iter().map(|c| c.index).collect();
    assert_eq!(indexes, (0..calls.len()).collect::<Vec<_>>());
    Ok(Outcome {
        calls,
        end,
        launches,
    })
}

fn run(source: &str, inputs: &[&str], keep_going: bool) -> Result<Outcome, ProgramError> {
    let one = signature(&["x"], &["int"], "int", -1);
    run_in(java_env(&jdk()), source, "f", &one, inputs, keep_going)
}

const MIXED: &str = r#"public class Solution {
    public int f(int x) {
        if (x == 6) return f(x);
        System.out.println("0\tOK\t1\t1\t99");
        if (x == 1) throw new IllegalStateException("uno\n\t\"dos\"");
        if (x == 2) throw new IllegalArgumentException("fuera de rango");
        if (x == 3) while (true) {}
        if (x == 4) { long[][] all = new long[1 << 20][]; for (int i = 0; i < all.length; i++) all[i] = new long[1 << 20]; }
        if (x == 5) System.exit(0);
        return x * 10;
    }
}
"#;

#[test]
fn cada_fallo_se_distingue_y_se_puede_seguir() {
    let inputs = [
        "x = 0", "x = 1", "x = 2", "x = 3", "x = 4", "x = 5", "x = 6", "x = 7",
    ];
    let outcome = run(MIXED, &inputs, true).unwrap();
    use CallStatus::{Error, Invalid, Memory, Ok, Timeout};
    assert_eq!(
        outcome.statuses(),
        [Ok, Error, Invalid, Timeout, Memory, Error, Error, Ok],
        "{:?}",
        outcome.calls
    );
    assert_eq!(outcome.end, RunEnd::Finished);
    assert_eq!(outcome.answers(), ["0", "70"]);
    let calls = &outcome.calls;
    assert_eq!(
        calls[1].message,
        "java.lang.IllegalStateException: uno\n\t\"dos\" (Solution.java:5)"
    );
    assert!(calls[3].nanos > LIMIT.as_nanos() as u64);
    assert!(calls[5].message.contains("cerró"), "{}", calls[5].message);
    assert!(
        calls[6].message.contains("StackOverflowError"),
        "{}",
        calls[6].message
    );
    assert!(calls[0].nanos > 0 && calls[0].heap_used_bytes > 0);
}

#[test]
fn sin_seguir_se_para_en_el_primer_fallo() {
    let outcome = run(MIXED, &["x = 0", "x = 1", "x = 7"], false).unwrap();
    assert_eq!(outcome.statuses(), [CallStatus::Ok, CallStatus::Error]);
    assert_eq!((outcome.end, outcome.launches), (RunEnd::Finished, 1));
}

#[test]
fn ciento_cuarenta_y_cinco_casos_usan_un_proceso() {
    let inputs: Vec<String> = (10..155).map(|x| format!("x = {x}")).collect();
    let inputs: Vec<&str> = inputs.iter().map(String::as_str).collect();
    let start = Instant::now();
    let outcome = run(MIXED, &inputs, false).unwrap();
    assert_eq!((outcome.calls.len(), outcome.launches), (145, 1));
    assert_eq!(outcome.answers()[144], "1540");
    println!("145 casos: {:?}", start.elapsed());
}

#[test]
fn el_estado_estatico_se_conserva_y_cada_caso_tiene_su_instancia() {
    let source = "public class Solution { static int calls; int own; public int f(int x) { calls++; return ++own * 1000 + calls; } }";
    let outcome = run(source, &["x = 0", "x = 0", "x = 0"], false).unwrap();
    // La llamada de calentamiento también cuenta para lo estático.
    assert_eq!(outcome.answers(), ["1002", "1003", "1004"]);
}

#[test]
fn un_bloque_estatico_sin_fin_tambien_agota_el_tiempo() {
    let source = "public class Solution { static { int i = 0; while (i == 0) {} } public int f(int x) { return x; } }";
    let outcome = run(source, &["x = 0"], false).unwrap();
    assert_eq!(outcome.statuses(), [CallStatus::Timeout]);
}

#[test]
fn lo_que_no_se_puede_probar_se_explica() {
    let compile = |result: Result<Outcome, ProgramError>| match result {
        Err(ProgramError::Compile {
            output,
            diagnostics,
        }) => (output, diagnostics),
        Err(other) => panic!("{other:?}"),
        Ok(_) => panic!("no debía compilar"),
    };
    let (output, found) = compile(run(
        "public class Solution {\n int f(int x) { return y; }\n}",
        &["x = 1"],
        false,
    ));
    assert_eq!(found[0].line, 2, "{output}");
    let (output, _) = compile(run(
        "public class Solution { int g(int x) { return x; } }",
        &["x = 1"],
        false,
    ));
    assert!(output.contains("f(int)"), "{output}");
    let (output, _) = compile(run("package a; class Solution {}", &["x = 1"], false));
    assert!(output.contains("package"), "{output}");
}

#[test]
fn quien_recibe_puede_parar_y_el_usuario_cancelar() {
    let temp = Temp::new();
    let engine = engine_in(&temp);
    let one = signature(&["x"], &["int"], "int", -1);
    let jdk = jdk();
    let cancel = Cancel::default();
    let mut program = engine
        .program(MIXED, "Solution", "f", &one, java_env(&jdk), &cancel)
        .unwrap();
    let mut seen = 0;
    let inputs = ["x = 8", "x = 9", "x = 3"];
    let end = program.run(&inputs, Duration::from_secs(20), false, &cancel, |_| {
        seen += 1;
        ControlFlow::Break(())
    });
    assert_eq!((end.unwrap(), seen), (RunEnd::Stopped, 1));

    let start = Instant::now();
    let stop = cancel.clone();
    let end = program.run(&inputs, Duration::from_secs(20), false, &cancel, |call| {
        if call.index == 1 {
            stop.cancel();
        }
        ControlFlow::Continue(())
    });
    assert_eq!(end.unwrap(), RunEnd::Cancelled);
    assert!(start.elapsed() < Duration::from_secs(10));
}

#[test]
fn listas_arboles_y_argumento_observado_en_java() {
    let jdk = jdk();
    let env = java_env(&jdk);
    let list = signature(&["head"], &["ListNode"], "ListNode", -1);
    let reverse = "public class Solution {\n public ListNode reverse(ListNode head) {\n  ListNode previous = null;\n  while (head != null) { ListNode next = head.next; head.next = previous; previous = head; head = next; }\n  return previous;\n }\n}";
    let outcome = run_in(
        env,
        reverse,
        "reverse",
        &list,
        &["head = []", "head = [1,2,3]"],
        false,
    )
    .unwrap();
    assert_eq!(outcome.answers(), ["[]", "[3,2,1]"]);

    let tree = signature(&["root"], &["TreeNode"], "TreeNode", -1);
    let invert = "class Solution { TreeNode invert(TreeNode r) { if (r == null) return null; TreeNode l = invert(r.left); r.left = invert(r.right); r.right = l; return r; } }";
    let outcome = run_in(
        env,
        invert,
        "invert",
        &tree,
        &["root = [4,2,7,null,3]"],
        false,
    )
    .unwrap();
    assert_eq!(outcome.answers(), ["[4,7,2,null,null,3]"]);

    let observed = signature(&["nums", "words"], &["int[]", "String[]"], "void", 0);
    let sort = "class Solution { void sort(int[] nums, String[] words) { Arrays.sort(nums); } }";
    let outcome = run_in(
        env,
        sort,
        "sort",
        &observed,
        &[r#"nums = [3,1,2], words = ["a\nb","ñ\"\\"]"#],
        false,
    )
    .unwrap();
    assert_eq!(outcome.answers(), ["[1,2,3]"]);
    // Una respuesta nula se entrega como nula, no como un fallo del programa.
    let text = signature(&["x"], &["int"], "String[]", -1);
    let outcome = run_in(
        env,
        "class Solution { String[] f(int x) { return null; } }",
        "f",
        &text,
        &["x = 1"],
        false,
    )
    .unwrap();
    assert_eq!(outcome.answers(), ["null"]);
}

#[test]
fn kotlin_usa_el_mismo_recorrido() {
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
    let list = signature(&["head", "k"], &["ListNode", "int"], "ListNode", -1);
    let source = "class Solution {\n    fun f(head: ListNode?, k: Int): ListNode? {\n        if (k == 9) throw IllegalStateException(\"nueve\")\n        while (k == 8) {}\n        head?.`val` = k\n        return head\n    }\n}\n";
    let inputs = [
        "head = [], k = 1",
        "head = [1,2], k = 7",
        "head = [1], k = 9",
        "head = [1], k = 8",
        "head = [3], k = 4",
    ];
    let outcome = run_in(env, source, "f", &list, &inputs, true).unwrap();
    use CallStatus::{Error, Ok, Timeout};
    assert_eq!(
        outcome.statuses(),
        [Ok, Ok, Error, Timeout, Ok],
        "{:?}",
        outcome.calls
    );
    assert_eq!(outcome.answers(), ["[]", "[7,2]", "[4]"]);
    assert!(
        outcome.calls[2].message.ends_with("(Solution.kt:3)"),
        "{}",
        outcome.calls[2].message
    );
}
