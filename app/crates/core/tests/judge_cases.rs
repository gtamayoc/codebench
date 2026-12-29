#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Las entradas del juez: válidas, distintas, reproducibles y repartidas por tamaño.

use std::collections::HashSet;

use codebench_core::json::Value;
use codebench_core::judge_cases::{DEFAULT_COUNT, Group, Input, Inputs, shares};
use codebench_core::limits::{Limits, detect, expand};
use codebench_core::problem::{ParamKind, Signature};
use codebench_core::typed;

fn signature(text: &str) -> Signature {
    Signature::parse(text, "").unwrap().unwrap()
}

fn all(limits: &[Limits], seed: i64, count: usize) -> Vec<Input> {
    let mut inputs = Inputs::new(limits, seed);
    shares(count)
        .into_iter()
        .flat_map(|(group, n)| inputs.take(group, n))
        .collect()
}

fn check_value(limit: &Limits, value: &Value) {
    let size = |n: usize| {
        let range = limit.size.unwrap();
        assert!(
            (range.min..=range.max).contains(&(n as i64)),
            "{limit:?}: {n}"
        );
    };
    let number = |value: &Value| {
        let range = limit.value.unwrap();
        let n = value.long_value().unwrap();
        assert!((range.min..=range.max).contains(&n), "{limit:?}: {n}");
        n
    };
    let text = |value: &Value| {
        let text = value.as_str().unwrap();
        let range = limit.length.unwrap();
        let count = text.chars().count() as i64;
        assert!(
            (range.min..=range.max).contains(&count),
            "{limit:?}: {text}"
        );
        let letters = expand(limit.alphabet.as_ref().unwrap());
        assert!(
            text.chars().all(|c| letters.contains(&c)),
            "{limit:?}: {text}"
        );
    };
    match limit.kind {
        ParamKind::Int => {
            number(value);
        }
        ParamKind::Boolean => assert!(matches!(value, Value::Bool(_))),
        ParamKind::String => text(value),
        ParamKind::IntArray | ParamKind::ListNode => {
            let items: Vec<i64> = value.as_array().unwrap().iter().map(number).collect();
            size(items.len());
            assert!(!limit.sorted || items.is_sorted());
            assert!(!limit.unique || items.iter().collect::<HashSet<_>>().len() == items.len());
        }
        ParamKind::TreeNode => {
            let items = value.as_array().unwrap();
            let nodes: Vec<&Value> = items.iter().filter(|v| **v != Value::Null).collect();
            size(nodes.len());
            nodes.into_iter().for_each(|v| {
                number(v);
            });
        }
        ParamKind::StringArray => {
            let items = value.as_array().unwrap();
            size(items.len());
            items.iter().for_each(text);
        }
        ParamKind::BooleanArray => size(value.as_array().unwrap().len()),
    }
}

#[test]
fn todas_las_firmas_dan_entradas_validas_y_distintas() {
    for (text, constraints) in [
        (
            "nums: int[]\ntarget: int\n-> int[]",
            "2 <= nums.length <= 10^4\n-10^9 <= nums[i] <= 10^9\n-10^9 <= target <= 10^9",
        ),
        (
            "a: int[]\nb: int[]\n-> int",
            "1 <= a.length, b.length <= 1000\n1 <= a[i], b[i] <= 2000\na is sorted in ascending order\nAll values in b are unique",
        ),
        (
            "s: String\nt: String\n-> boolean",
            "0 <= s.length, t.length <= 5000\ns and t consist of lowercase English letters",
        ),
        (
            "words: String[]\n-> String",
            "1 <= words.length <= 200\n0 <= words[i].length <= 200",
        ),
        (
            "a: ListNode\nb: ListNode\n-> ListNode",
            "The number of nodes in each list is in the range [0, 50].\n-100 <= Node.val <= 100\nBoth a and b are sorted in non-decreasing order.",
        ),
        (
            "root: TreeNode\nk: int\n-> TreeNode",
            "The number of nodes in the tree is in the range [1, 2000].\n0 <= Node.val <= 10^4\n1 <= k <= 10^4",
        ),
        (
            "flags: boolean[]\non: boolean\n-> int",
            "1 <= flags.length <= 3000",
        ),
    ] {
        let signature = signature(text);
        let limits = detect(&signature, constraints);
        let inputs = all(&limits, 42, DEFAULT_COUNT);
        assert_eq!(inputs.len(), DEFAULT_COUNT, "{text}");
        let distinct: HashSet<&str> = inputs.iter().map(|i| i.text.as_str()).collect();
        assert_eq!(distinct.len(), DEFAULT_COUNT, "{text}");
        for input in &inputs {
            let values = typed::arguments(&signature, &input.text).unwrap();
            for (limit, value) in limits.iter().zip(&values) {
                check_value(limit, value);
            }
        }
        // Los grandes llegan al tamaño máximo de los límites.
        let large: Vec<&Input> = inputs.iter().filter(|i| i.group == Group::Large).collect();
        let [.., (_, wanted)] = shares(DEFAULT_COUNT);
        assert_eq!(large.len(), wanted);
        let most = limits
            .iter()
            .filter_map(|l| l.size.or(l.length))
            .map(|r| r.max as usize)
            .max();
        assert!(large.iter().all(|i| i.weight >= most.unwrap()), "{text}");
    }
}

#[test]
fn la_misma_semilla_repite_las_entradas() {
    let limits = detect(
        &signature("nums: int[]\nk: int\n-> int"),
        "1 <= nums.length <= 300",
    );
    assert_eq!(all(&limits, 5, 60), all(&limits, 5, 60));
    assert_ne!(all(&limits, 5, 60), all(&limits, 6, 60));
}

#[test]
fn un_dominio_pequeno_da_menos_casos_sin_repetir() {
    let limits = detect(&signature("n: int\n-> int"), "1 <= n <= 45");
    let inputs = all(&limits, 1, DEFAULT_COUNT);
    let distinct: HashSet<&str> = inputs.iter().map(|i| i.text.as_str()).collect();
    assert_eq!(distinct.len(), inputs.len());
    assert!((35..=45).contains(&inputs.len()), "{}", inputs.len());
    assert!(distinct.contains("n = 1") && distinct.contains("n = 45"));
}

#[test]
fn los_bordes_cubren_lo_habitual() {
    let limits = detect(
        &signature("nums: int[]\n-> int"),
        "1 <= nums.length <= 1000\n-50 <= nums[i] <= 50",
    );
    let signature = signature("nums: int[]\n-> int");
    let mut inputs = Inputs::new(&limits, 3);
    let edges: Vec<Vec<i64>> = inputs
        .take(Group::Edge, 43)
        .iter()
        .map(|input| {
            let values = typed::arguments(&signature, &input.text).unwrap();
            values[0]
                .as_array()
                .unwrap()
                .iter()
                .filter_map(Value::long_value)
                .collect()
        })
        .collect();
    let some = |test: &dyn Fn(&[i64]) -> bool| edges.iter().any(|e| test(e));
    assert!(some(&|e| e.len() == 1));
    assert!(some(&|e| e.len() > 3 && e.iter().all(|n| *n == e[0])));
    assert!(some(&|e| e.len() > 3
        && e.is_sorted()
        && e[0] != e[e.len() - 1]));
    assert!(some(&|e| e.len() > 3
        && e.iter().rev().is_sorted()
        && e[0] != e[e.len() - 1]));
    assert!(some(&|e| e.contains(&-50) && e.contains(&50)));
    assert!(some(
        &|e| e.iter().any(|n| *n < 0) && e.iter().any(|n| *n > 0)
    ));
}

#[test]
fn los_casos_enormes_tienen_un_tope() {
    let limits = detect(
        &signature("a: int[]\nb: int[]\nc: int[]\n-> int"),
        "1 <= a.length, b.length, c.length <= 10^5\n-10^9 <= a[i], b[i], c[i] <= 10^9",
    );
    let mut inputs = Inputs::new(&limits, 9);
    let large = inputs.take(Group::Large, 50);
    let bytes: usize = large.iter().map(|i| i.text.len()).sum();
    assert_eq!(large.len(), 50);
    assert!(inputs.reduced && bytes < 46 * 1024 * 1024, "{bytes}");
}
