#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! El motor de Leet: textos generados contra los fixtures de Java y ejecuciones reales con el JDK instalado.

mod common;

use std::fs;
use std::os::windows::fs::OpenOptionsExt;
use std::sync::OnceLock;
use std::time::Duration;

use codebench_core::engine::{
    self, CaseStatus, Environment, Language, Progress, RUN_TIMEOUT, Status, Suite, diagnostics,
    harness,
};
use codebench_core::json;
use codebench_core::problem::{Signature, TestCase};
use codebench_core::process::Cancel;
use common::fixtures::{cases, fixture, text};
use common::java::{engine_in, java_env, jdk, kotlin_compiler, kotlin_home, signature};
use common::temp::Temp;

fn language(value: &serde_json::Value) -> Language {
    Language::from_name(text(value)).unwrap()
}

#[test]
fn el_arnes_es_identico_al_de_java() {
    for entry in cases("harness.json", "languages") {
        let language = language(&entry["language"]);
        let kotlin = language == Language::Kotlin;
        assert_eq!(
            format!("{}{}", harness::CLASS, language.extension()),
            text(&entry["fileName"])
        );
        assert_eq!(
            harness::run_source(kotlin, "Solution"),
            text(&entry["runSource"])
        );
        for tests in entry["tests"].as_array().unwrap() {
            let inputs: Vec<Option<&str>> = tests["cases"]
                .as_array()
                .unwrap()
                .iter()
                .map(|c| (!c["data"].as_bool().unwrap()).then(|| text(&c["input"])))
                .collect();
            let source = harness::test_source(kotlin, "Solution", text(&tests["method"]), &inputs);
            assert_eq!(source, text(&tests["source"]));
        }
    }
}

#[test]
fn los_imports_y_el_paquete_se_tratan_como_en_java() {
    for case in cases("harness.json", "sources") {
        let source = text(&case["source"]);
        assert_eq!(
            engine::prepare(source, Language::Java),
            text(&case["preparedJava"])
        );
        assert_eq!(
            engine::prepare(source, Language::Kotlin),
            text(&case["preparedKotlin"])
        );
    }
}

#[test]
fn una_linea_package_se_rechaza_como_en_java_y_lo_demas_llega_a_javac() {
    let jdk = jdk();
    for case in cases("harness.json", "sources") {
        let source = text(&case["source"]);
        let rejection = text(&case["packageError"]);
        let execution = engine_in(&Temp::new()).run(
            source,
            "Solution",
            RUN_TIMEOUT,
            java_env(&jdk),
            &Cancel::default(),
        );
        if rejection.is_empty() {
            assert!(execution.compile_nanos > 0, "{source:?}: {execution:?}");
            assert!(!execution.compile_output.contains("Quita la línea"));
        } else {
            assert_eq!(execution.status, Status::CompileError, "{source:?}");
            assert_eq!(execution.compile_output, rejection);
            assert_eq!(execution.compile_nanos, 0, "no hace falta compilar");
        }
    }
}

#[test]
fn sin_jdk_se_dice_antes_de_compilar() {
    let jdk = jdk();
    let env = Environment {
        jdk: None,
        ..java_env(&jdk)
    };
    let source = solution("");
    let execution =
        engine_in(&Temp::new()).run(&source, "Solution", RUN_TIMEOUT, env, &Cancel::default());
    assert_eq!(execution.status, Status::CompileError);
    assert!(execution.compile_output.contains("JDK"), "{execution:?}");
}

#[test]
fn los_diagnosticos_son_los_de_java() {
    let all: serde_json::Value = serde_json::from_str(&fixture("diagnostics.json")).unwrap();
    for case in all.as_array().unwrap() {
        let found = diagnostics::errors_for(text(&case["output"]), text(&case["fileName"]));
        assert_eq!(
            serde_json::to_value(found).unwrap(),
            case["errors"],
            "{case}"
        );
    }
}

fn run_main(source: &str, timeout: Duration) -> engine::Execution {
    let temp = Temp::new();
    let jdk = jdk();
    let env = Environment {
        language: Language::Java,
        jdk: Some(&jdk),
        kotlinc: None,
        kotlin_compiler: None,
    };
    let execution = engine_in(&temp).run(source, "Solution", timeout, env, &Cancel::default());
    // No quedan carpetas temporales.
    assert_eq!(fs::read_dir(temp.0.join("runs")).unwrap().count(), 0);
    execution
}

fn solution(body: &str) -> String {
    format!(
        "public class Solution {{\n    public static void main(String[] args) {{\n        {body}\n    }}\n}}\n"
    )
}

#[test]
fn ejecuta_main_y_mide() {
    let body =
        r#"System.out.println(new ArrayList<>(List.of("ñ", "á"))); System.err.println("aviso");"#;
    let execution = run_main(&solution(body), RUN_TIMEOUT);
    assert_eq!(execution.status, Status::Ok, "{execution:?}");
    assert_eq!(execution.stdout.trim(), "[ñ, á]");
    assert_eq!(execution.stderr.trim(), "aviso");
    assert!(execution.metrics.elapsed_nanos > 0 && execution.metrics.heap_max_bytes > 0);
    assert!(execution.run_nanos > 0 && execution.jvm_nanos > 0 && execution.compile_nanos > 0);
    assert_eq!(execution.message, "Ejecución correcta");
}

#[test]
fn un_error_de_compilacion_indica_la_linea() {
    let execution = run_main(&solution("int x = \"ñ\";"), RUN_TIMEOUT);
    assert_eq!(execution.status, Status::CompileError);
    assert_eq!(execution.diagnostics.len(), 1, "{execution:?}");
    assert_eq!(execution.diagnostics[0].line, 3);
    assert!(
        execution
            .compile_output
            .starts_with("Solution.java:3: error"),
        "{}",
        execution.compile_output
    );
}

#[test]
fn una_excepcion_es_un_error_en_ejecucion() {
    let execution = run_main(
        &solution("throw new IllegalStateException(\"falló\");"),
        RUN_TIMEOUT,
    );
    assert_eq!(execution.status, Status::RuntimeError);
    assert_eq!(execution.exit_code, 1);
    assert!(
        execution.stderr.contains("IllegalStateException: falló"),
        "{}",
        execution.stderr
    );
}

#[test]
fn un_bucle_infinito_agota_el_tiempo() {
    let execution = run_main(&solution("while (true) {}"), Duration::from_millis(1_500));
    assert_eq!(execution.status, Status::Timeout, "{execution:?}");
    assert_eq!(execution.message, "Tiempo agotado (1,500 ms)");
}

fn case(input: &str, expected: &str) -> TestCase {
    TestCase {
        id: input.into(),
        name: input.into(),
        input: input.into(),
        expected: expected.into(),
        example: false,
        data: false,
        has_expected: true,
        language: Language::Java,
        provenance: String::new(),
    }
}

fn data_case(input: &str, expected: &str) -> TestCase {
    TestCase {
        data: true,
        ..case(input, expected)
    }
}

fn statuses(report: &engine::TestReport) -> Vec<CaseStatus> {
    report.results.iter().map(|r| r.status).collect()
}

fn run_suite(env: Environment, suite: &Suite, timeout: Duration) -> engine::TestReport {
    let temp = Temp::new();
    let mut started = Vec::new();
    let mut finished = 0;
    let report =
        engine_in(&temp).run_all(
            suite,
            timeout,
            env,
            &Cancel::default(),
            |progress| match progress {
                Progress::Started(i) => started.push(i),
                Progress::Finished(_) => finished += 1,
            },
        );
    assert_eq!(started.len(), report.results.len());
    assert_eq!(finished, report.results.len());
    report
}

/// Un caso de cada resultado: acierta, falla, lanza una excepción, no termina y no tiene esperado. Se ejecutan una vez.
fn one_of_each() -> &'static engine::TestReport {
    static REPORT: OnceLock<engine::TestReport> = OnceLock::new();
    REPORT.get_or_init(|| {
        let source = "public class Solution {\n    public int f(int x) {\n        if (x == 2) throw new RuntimeException(\"dos\");\n        System.out.println(\"x=\" + x);\n        while (x == 3) {}\n        return x * 10;\n    }\n}\n";
        let mut without_expected = case("4", "40");
        without_expected.has_expected = false;
        let cases = [
            case("1", " 10 "),
            case("1", "11"),
            case("2", "0"),
            case("3", "0"),
            without_expected,
        ];
        let suite = Suite {
            source,
            class_name: "Solution",
            method: "f",
            signature: None,
            cases: &cases,
        };
        // El límite incluye arrancar una JVM por caso: con el equipo ocupado, 2 s no bastaban.
        let report = run_suite(java_env(&jdk()), &suite, Duration::from_secs(6));
        assert!(report.compiled, "{}", report.compile_output);
        report
    })
}

#[test]
fn cada_caso_tiene_su_resultado() {
    use CaseStatus::{Error, Failed, Passed, Timeout};
    let report = one_of_each();
    assert_eq!(statuses(report), [Passed, Failed, Error, Timeout, Failed]);
}

#[test]
fn un_caso_que_falla_dice_lo_que_obtuvo() {
    assert_eq!(one_of_each().results[1].actual, "10");
}

#[test]
fn lo_impreso_acompana_a_cada_caso_tambien_al_que_no_termina() {
    let results = one_of_each().results.iter();
    let printed: Vec<&str> = results.map(|r| r.stdout.trim()).collect();
    assert_eq!(printed, ["x=1", "x=1", "", "x=3", "x=4"]);
}

#[test]
fn una_excepcion_se_explica_en_su_caso() {
    let message = &one_of_each().results[2].message;
    assert!(message.contains("dos"), "{message}");
}

#[test]
fn cada_caso_mide_su_tiempo_y_su_memoria() {
    let result = &one_of_each().results[0];
    assert!(result.run_nanos > 0 && result.heap_used_bytes > 0);
}

#[test]
fn los_casos_tipados_convierten_nodos_y_miran_el_argumento_observado() {
    let source = "public class Solution {\n    public ListNode reverse(ListNode head) {\n        ListNode previous = null;\n        while (head != null) { ListNode next = head.next; head.next = previous; previous = head; head = next; }\n        return previous;\n    }\n}\n";
    let jdk = jdk();
    let reverse = signature(&["head"], &["ListNode"], "ListNode", -1);
    let cases = [
        data_case("head = [1,2,3]", "[3,2,1]"),
        data_case("head = []", "[]"),
        data_case("head = [1]", "[2]"),
    ];
    let suite = Suite {
        source,
        class_name: "Solution",
        method: "reverse",
        signature: Some(&reverse),
        cases: &cases,
    };
    let report = run_suite(java_env(&jdk), &suite, RUN_TIMEOUT);
    use CaseStatus::{Failed, Passed};
    assert_eq!(statuses(&report), [Passed, Passed, Failed], "{report:?}");

    let sort = signature(&["nums"], &["int[]"], "void", 0);
    let cases = [data_case("nums = [3,1,2]", "[1,2,3]")];
    let suite = Suite {
        source: "public class Solution { public void sort(int[] nums) { Arrays.sort(nums); } }",
        method: "sort",
        signature: Some(&sort),
        cases: &cases,
        ..suite
    };
    let report = run_suite(java_env(&jdk), &suite, RUN_TIMEOUT);
    assert_eq!(statuses(&report), [Passed], "{report:?}");
}

#[test]
fn una_entrada_no_valida_no_llega_a_compilar() {
    let one = signature(&["n"], &["int"], "int", -1);
    let cases = [data_case("n = System.exit(1)", "1")];
    let suite = Suite {
        source: "class Solution {}",
        class_name: "Solution",
        method: "f",
        signature: Some(&one),
        cases: &cases,
    };
    let jdk = jdk();
    let report = run_suite(java_env(&jdk), &suite, RUN_TIMEOUT);
    assert!(!report.compiled);
    assert!(
        report.compile_output.contains("JSON no válido"),
        "{}",
        report.compile_output
    );
}

#[test]
fn las_clases_de_nodo_y_los_archivos_de_caso_son_los_de_java() {
    for entry in cases("harness.json", "languages") {
        let language = language(&entry["language"]);
        for tests in entry["tests"].as_array().unwrap() {
            let method = text(&tests["method"]);
            let parse = |value: &serde_json::Value| {
                Signature::from_json(&json::parse(&value.to_string()).unwrap()).unwrap()
            };
            let typed: Vec<TestCase> = tests["cases"]
                .as_array()
                .unwrap()
                .iter()
                .map(|c| {
                    let case = case(text(&c["input"]), text(&c["expected"]));
                    TestCase {
                        data: c["data"].as_bool().unwrap(),
                        ..case
                    }
                })
                .collect();
            let signature = tests["cases"]
                .as_array()
                .unwrap()
                .iter()
                .find(|c| c["data"].as_bool().unwrap())
                .map(|c| parse(&c["signature"]));
            for (key, source) in [
                ("nodeSources", "class Solution {}"),
                ("nodeSourcesWithOwnListNode", "class ListNode {}"),
            ] {
                let suite = Suite {
                    source,
                    class_name: "Solution",
                    method,
                    signature: signature.as_ref(),
                    cases: &typed,
                };
                assert_eq!(
                    engine::node_sources(&suite, language),
                    text(&tests[key]),
                    "{key}"
                );
            }
            for file in tests["caseFiles"].as_array().unwrap() {
                let case = &tests["cases"][file["index"].as_u64().unwrap() as usize];
                let suite = Suite {
                    source: "",
                    class_name: "Solution",
                    method,
                    signature: None,
                    cases: &typed,
                };
                let signature = parse(&case["signature"]);
                let values =
                    codebench_core::typed::arguments(&signature, text(&case["input"])).unwrap();
                assert_eq!(
                    engine::case_file(&suite, &signature, values),
                    text(&file["content"])
                );
            }
        }
    }
}

#[test]
fn kotlin_compila_ejecuta_y_prueba() {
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
    let source = "class Solution {\n    fun sum(nums: IntArray): Int = nums.sum()\n}\n\nfun main(args: Array<String>) {\n    println(\"año \" + Solution().sum(intArrayOf(1, 2)))\n}\n";
    let execution = engine_in(&temp).run(source, "Solution", RUN_TIMEOUT, env, &Cancel::default());
    assert_eq!(execution.status, Status::Ok, "{execution:?}");
    assert_eq!(execution.stdout.trim(), "año 3");
    assert!(execution.metrics.elapsed_nanos > 0);

    let one = signature(&["nums"], &["int[]"], "int", -1);
    let cases = [
        case("intArrayOf(2, 3)", "5"),
        data_case("nums = [4,4]", "8"),
    ];
    let suite = Suite {
        source,
        class_name: "Solution",
        method: "sum",
        signature: Some(&one),
        cases: &cases,
    };
    let report = run_suite(env, &suite, RUN_TIMEOUT);
    assert_eq!(
        statuses(&report),
        [CaseStatus::Passed, CaseStatus::Passed],
        "{report:?}"
    );

    let broken = engine_in(&temp).run(
        "fun main() {\n    val x: Int = \"a\"\n}\n",
        "Solution",
        RUN_TIMEOUT,
        env,
        &Cancel::default(),
    );
    assert_eq!(broken.status, Status::CompileError);
    assert_eq!(
        broken.diagnostics.first().map(|d| d.line),
        Some(2),
        "{broken:?}"
    );
}

#[test]
fn sin_kotlinc_se_explica_como_instalarlo() {
    let jdk = jdk();
    let env = Environment {
        language: Language::Kotlin,
        jdk: Some(&jdk),
        kotlinc: None,
        kotlin_compiler: None,
    };
    let temp = Temp::new();
    let execution = engine_in(&temp).run(
        "fun main() {}",
        "Solution",
        RUN_TIMEOUT,
        env,
        &Cancel::default(),
    );
    assert!(
        execution.compile_output.contains("KOTLIN_HOME"),
        "{}",
        execution.compile_output
    );
}

#[test]
fn sin_jdk_17_para_kotlin_se_explica_con_el_boton_de_jdk() {
    let jdk = jdk();
    // Las rutas no se abren: el error aparece antes de compilar, así que no hace falta el compilador.
    let kotlinc = codebench_core::tools::Kotlinc {
        lib: "lib".into(),
        stdlib_jar: "kotlin-stdlib.jar".into(),
    };
    let env = Environment {
        language: Language::Kotlin,
        jdk: Some(&jdk),
        kotlinc: Some(&kotlinc),
        kotlin_compiler: None,
    };
    let temp = Temp::new();
    let execution = engine_in(&temp).run(
        "fun main() {}",
        "Solution",
        RUN_TIMEOUT,
        env,
        &Cancel::default(),
    );
    assert_eq!(execution.status, Status::CompileError, "{execution:?}");
    assert!(
        execution.compile_output.contains("JDK 17"),
        "{}",
        execution.compile_output
    );
}

#[test]
fn detener_no_empieza_los_casos_siguientes() {
    let cases = [case("1", "1"), case("2", "2")];
    let suite = Suite {
        source: "public class Solution { public int f(int x) { return x; } }",
        class_name: "Solution",
        method: "f",
        signature: None,
        cases: &cases,
    };
    let jdk = jdk();
    let temp = Temp::new();
    let cancel = Cancel::default();
    let stop = cancel.clone();
    let report =
        engine_in(&temp).run_all(&suite, RUN_TIMEOUT, java_env(&jdk), &cancel, |progress| {
            if matches!(progress, Progress::Finished(_)) {
                stop.cancel();
            }
        });
    assert_eq!(report.results.len(), 1);
}

#[test]
fn un_dato_tipado_mal_escrito_no_se_presenta_como_error_interno() {
    let source =
        "public class Solution {\n    public int f(int x) {\n        return x;\n    }\n}\n";
    let signature = common::java::signature(&["x"], &["int"], "int", 0);
    let cases = [data_case("no es un número", "1")];
    let suite = Suite {
        source,
        class_name: "Solution",
        method: "f",
        signature: Some(&signature),
        cases: &cases,
    };
    let jdk = jdk();
    let report = run_suite(java_env(&jdk), &suite, Duration::from_millis(2_000));
    assert!(
        !report.compiled && !report.compile_output.contains("Error interno"),
        "{}",
        report.compile_output
    );
}

#[test]
fn una_carpeta_temporal_que_no_se_puede_borrar_queda_en_el_registro() {
    let temp = Temp::new();
    let cases = [case("1", "1")];
    let suite = Suite {
        source: "class Solution { int f(int x) { return x; } }",
        class_name: "Solution",
        method: "f",
        signature: None,
        cases: &cases,
    };
    let mut held = None;
    let report = engine_in(&temp).run_all(
        &suite,
        RUN_TIMEOUT,
        java_env(&jdk()),
        &Cancel::default(),
        |_| {
            let folder = fs::read_dir(temp.0.join("runs")).unwrap().next().unwrap();
            let file = folder.unwrap().path().join("Solution.java");
            // Abierto sin compartirlo: Windows no deja borrarlo.
            held.get_or_insert_with(|| {
                let mut options = fs::OpenOptions::new();
                options.read(true).share_mode(0).open(file).unwrap()
            });
        },
    );
    assert_eq!(statuses(&report), [CaseStatus::Passed]);
    let left = fs::read_dir(temp.0.join("runs")).unwrap().next().unwrap();
    let left = left.unwrap().path().display().to_string();
    assert!(temp.log().contains(&left), "{}", temp.log());
    drop(held);
}

#[test]
fn un_nombre_de_clase_que_no_lo_es_no_llega_a_compilar() {
    let one = signature(&["x"], &["int"], "int", -1);
    let cases = [case("1", "1")];
    let jdk = jdk();
    for class_name in ["1X", "a b", "", "A{}class B", "../A"] {
        let temp = Temp::new();
        let engine = engine_in(&temp);
        let (env, cancel) = (java_env(&jdk), Cancel::default());
        let ran = engine.run("class A {}", class_name, RUN_TIMEOUT, env, &cancel);
        assert_eq!(ran.status, Status::InternalError, "{class_name}");
        assert!(ran.message.contains(class_name), "{}", ran.message);
        let suite = Suite {
            source: "class A { int f(int x) { return x; } }",
            class_name,
            method: "f",
            signature: None,
            cases: &cases,
        };
        let report = engine.run_all(&suite, RUN_TIMEOUT, env, &cancel, |_| {});
        assert!(!report.compiled);
        assert!(report.compile_output.starts_with("Error interno"));
        let program = engine.program("class A {}", class_name, "f", &one, env, &cancel);
        assert!(program.is_err());
        assert!(!temp.0.join("runs").exists(), "{class_name}");
    }
}
