#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Crear el juez con una solución de referencia: aciertos, rechazos, lentitud y errores.

mod common;

use std::sync::OnceLock;
use std::time::{Duration, Instant};

use codebench_core::engine::Language;
use codebench_core::engine::build::{BuildError, Built, Request};
use codebench_core::engine::submit::Verdict;
use codebench_core::judge::Reference;
use codebench_core::limits::{Reason, detect};
use codebench_core::problem::{Signature, TestCase};
use codebench_core::process::Cancel;
use common::java::{engine_in, java_env, jdk, signature};
use common::temp::Temp;

const TWO_SUM: &str = "2 <= nums.length <= 3000\n-10^9 <= nums[i] <= 10^9\n-10^9 <= target <= 10^9";

fn two_sum() -> Signature {
    signature(&["nums", "target"], &["int[]", "int"], "int[]", -1)
}

fn build(
    source: &str,
    signature: &Signature,
    constraints: &str,
    count: usize,
    own: &[TestCase],
) -> Result<Built, BuildError> {
    let temp = Temp::new();
    let jdk = jdk();
    let request = Request {
        class_name: "Solution",
        method: "f",
        signature,
        constraints,
        limits: detect(signature, constraints),
        count,
        seed: 11,
        time_limit_ms: 2_000,
        reference: Reference {
            language: Language::Java,
            code: source.into(),
        },
        reference_limit: Duration::from_millis(1_500),
        own_cases: own,
        own_language: Language::Java,
    };
    let mut last = 0;
    let built = engine_in(&temp).build_judge(
        &request,
        java_env(&jdk),
        &Cancel::default(),
        |done, total| {
            assert!(done <= total && total == count, "{done}/{total}");
            last = done;
        },
    );
    if let Ok(built) = &built {
        assert!(last >= built.judge.cases.len().min(1));
    }
    built
}

fn own(name: &str, input: &str, expected: &str, data: bool) -> TestCase {
    TestCase {
        data,
        ..TestCase::new(name, input, expected)
    }
}

/// Fuerza bruta que solo admite entradas con exactamente una solución.
const BRUTE: &str = "class Solution { int[] f(int[] nums, int target) { int[] r = null; int found = 0;
 for (int i = 0; i < nums.length; i++) for (int j = i + 1; j < nums.length; j++) if (nums[i] + nums[j] == target) { r = new int[]{i, j}; found++; }
 if (found != 1) throw new IllegalArgumentException(\"una solución\"); return r; } }";

const REQUESTED: usize = 60;

/// El juez de `BRUTE`, creado una vez para todas las pruebas que lo miran.
fn brute_judge() -> &'static Built {
    static BUILT: OnceLock<Built> = OnceLock::new();
    BUILT.get_or_init(|| {
        let mine = [
            own("Ejemplo", "nums = [2,7,11,15], target = 9", "[0, 1]", true),
            own("Expresión", "new int[]{3, 3}, 6", "[0, 1]", false),
        ];
        build(BRUTE, &two_sum(), TWO_SUM, REQUESTED, &mine).unwrap()
    })
}

#[test]
fn las_entradas_que_la_referencia_rechaza_se_sustituyen() {
    let built = brute_judge();
    assert!(built.discarded > 0);
    assert_eq!(built.requested, REQUESTED);
    // Con la mayoría basta: un grupo puede quedarse sin entradas distintas que valgan.
    let cases = built.judge.cases.len();
    assert!(cases >= REQUESTED * 9 / 10, "{cases}");
    assert_eq!(
        (built.judge.timing_only(), built.low_coverage()),
        (0, false)
    );
}

#[test]
fn un_juez_recien_creado_esta_al_dia() {
    let judge = &brute_judge().judge;
    assert!(!judge.is_outdated(Some(&two_sum()), TWO_SUM));
}

/// Un fallo sale primero con una entrada legible.
#[test]
fn los_casos_van_de_menor_a_mayor() {
    let cases = &brute_judge().judge.cases;
    assert!(cases[0].input.len() < 60);
    assert!(cases.last().unwrap().input.len() > 5_000);
}

#[test]
fn el_juez_distingue_una_solucion_correcta_de_otra_que_no() {
    let (temp, jdk) = (Temp::new(), jdk());
    let submit = |body: &str| {
        let source = format!("class Solution {{ int[] f(int[] nums, int target) {{ {body} }} }}");
        engine_in(&temp).submit(
            &source,
            "Solution",
            "f",
            &two_sum(),
            &brute_judge().judge,
            java_env(&jdk),
            &Cancel::default(),
            |_| {},
        )
    };
    let good = submit(
        "Map<Integer, Integer> seen = new HashMap<>(); for (int i = 0; ; i++) { Integer j = seen.get(target - nums[i]); if (j != null) return new int[]{j, i}; seen.put(nums[i], i); }",
    );
    assert_eq!(good.verdict, Verdict::Accepted, "{good:?}");
    let wrong = submit("return new int[]{0, 1};");
    assert_eq!(wrong.verdict, Verdict::WrongAnswer);
}

#[test]
fn una_referencia_que_falla_un_caso_propio_no_sirve() {
    let signature = two_sum();
    let zero = "class Solution { int[] f(int[] nums, int target) { return new int[]{0, 0}; } }";
    for (case, actual) in [
        (
            own("Mío", "nums = [2,7], target = 9", "[0,1]", true),
            "[0,0]",
        ),
        (own("Mío", "new int[]{2, 7}, 9", "[0, 1]", false), "[0, 0]"),
    ] {
        let error = build(zero, &signature, TWO_SUM, 20, std::slice::from_ref(&case)).unwrap_err();
        match error {
            BuildError::OwnCase {
                name,
                expected,
                actual: found,
            } => assert_eq!(
                (name.as_str(), expected, found.as_str()),
                ("Mío", case.expected, actual)
            ),
            other => panic!("{other:?}"),
        }
    }
}

#[test]
fn los_errores_de_la_referencia_se_explican() {
    let one = signature(&["n"], &["int"], "int", -1);
    let build = |body: &str| {
        let source = format!("class Solution {{ int f(int n) {{ {body} }} }}");
        build(&source, &one, "1 <= n <= 1000", 20, &[]).unwrap_err()
    };
    match build("return 10 / (n - 1);") {
        BuildError::Crash { input, message } => {
            assert_eq!(input, "n = 1");
            assert!(message.contains("ArithmeticException"), "{message}");
        }
        other => panic!("{other:?}"),
    }
    assert!(matches!(
        build("throw new IllegalArgumentException();"),
        BuildError::Rejected
    ));
    assert!(
        matches!(build("return m;"), BuildError::Compile { diagnostics, .. } if diagnostics.len() == 1)
    );
}

#[test]
fn una_referencia_lenta_deja_casos_solo_de_tiempo() {
    let one = signature(&["nums"], &["int[]"], "int", -1);
    // Los de tamaño máximo no terminan: el resto sí.
    let source = "class Solution { int f(int[] nums) { while (nums.length == 5000) {} return nums.length; } }";
    let start = Instant::now();
    let built = build(
        source,
        &one,
        "1 <= nums.length <= 5000\n1 <= nums[i] <= 9",
        50,
        &[],
    )
    .unwrap();
    // Tras tres seguidos no se intenta con los demás.
    assert!(start.elapsed().as_secs() < 25, "{:?}", start.elapsed());
    let judge = &built.judge;
    assert_eq!(
        (judge.cases.len(), judge.timing_only(), built.discarded),
        (50, 5, 0)
    );
    assert!(judge.cases[45..].iter().all(|c| c.expected.is_none()));
    assert!(!built.low_coverage());
}

#[test]
fn una_cantidad_de_casos_fuera_de_los_limites_no_crea_un_juez() {
    let one = signature(&["n"], &["int"], "int", -1);
    let source = "class Solution { int f(int n) { return n; } }";
    let count = build(source, &one, "1 <= n <= 9000", 19, &[]).unwrap_err();
    assert!(matches!(count, BuildError::Limits(invalid) if invalid.reason == Reason::Count));
}

#[test]
fn cancelar_no_devuelve_un_juez() {
    let one = signature(&["n"], &["int"], "int", -1);
    let temp = Temp::new();
    let jdk = jdk();
    let cancel = Cancel::default();
    let stop = cancel.clone();
    let request = Request {
        class_name: "Solution",
        method: "f",
        signature: &one,
        constraints: "",
        limits: detect(&one, ""),
        count: 100,
        seed: 1,
        time_limit_ms: 2_000,
        reference: Reference {
            language: Language::Java,
            code:
                "class Solution { int f(int n) throws Exception { Thread.sleep(300); return n; } }"
                    .into(),
        },
        reference_limit: Duration::from_millis(1_500),
        own_cases: &[],
        own_language: Language::Java,
    };
    let result = engine_in(&temp).build_judge(&request, java_env(&jdk), &cancel, |done, _| {
        if done == 2 {
            stop.cancel();
        }
    });
    assert!(matches!(result, Err(BuildError::Cancelled)));
}

/// Los casos escritos como expresión solo se prueban si la referencia está en el lenguaje de la sesión.
#[test]
fn el_lenguaje_de_la_referencia_se_reconoce_en_minusculas() {
    let one = signature(&["n"], &["int"], "int", -1);
    let temp = Temp::new();
    let jdk = jdk();
    let request = Request {
        class_name: "Solution",
        method: "f",
        signature: &one,
        constraints: "",
        limits: detect(&one, ""),
        count: 20,
        seed: 1,
        time_limit_ms: 2_000,
        reference: serde_json::from_str(
            r#"{"language":"java","code":"class Solution { int f(int n) { return n; } }"}"#,
        )
        .unwrap(),
        reference_limit: Duration::from_millis(1_500),
        own_cases: &[own("Mío", "1 + 1", "3", false)],
        own_language: Language::Java,
    };
    let result =
        engine_in(&temp).build_judge(&request, java_env(&jdk), &Cancel::default(), |_, _| {});
    assert!(
        matches!(&result, Err(BuildError::OwnCase { actual, .. }) if actual == "2"),
        "{result:?}"
    );
}
