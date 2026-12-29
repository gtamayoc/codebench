//! El problema de ejemplo con firma y casos juez: se puede enviar nada más crearlo, sin preparar nada.
//!
//! [`Session::sample`] sigue siendo la sesión que crea la app Java; aquí se completa.

use crate::generator::Random;
use crate::i18n::Texts;
use crate::judge::{self, DEFAULT_TIME_LIMIT_MS, FORMAT, Judge, JudgeCase, Reference};
use crate::judge_cases::{DEFAULT_COUNT, Inputs, shares};
use crate::language::Language;
use crate::limits;
use crate::problem::{ParamKind, Signature, TestCase};
use crate::session::{Session, sample_code};

const SEED: i64 = 1502;
const CONSTRAINTS: &str = "2 <= arr.length <= 1000\n-10^6 <= arr[i] <= 10^6";
const MAX_VALUE: i64 = 1_000_000;

pub fn ready(name: &str, texts: Texts) -> (Session, Judge) {
    let signature = Signature {
        names: vec!["arr".into()],
        types: vec![ParamKind::IntArray],
        returns: Some(ParamKind::Boolean),
        observed_argument: -1,
    };
    let mut session = Session::sample(name, texts);
    session.statement = texts.get("sample.statement").into();
    session.constraints = CONSTRAINTS.into();
    // Escritos como datos valen igual en Java y en Kotlin.
    session.cases = [
        ("case.progression", "[3,5,7,9]", "true"),
        ("case.none", "[1,2,4,8]", "false"),
        ("case.equal", "[5,5,5,5]", "true"),
        ("case.descending", "[20,15,10,5]", "true"),
    ]
    .map(|(name, values, expected)| TestCase {
        data: true,
        example: true,
        ..TestCase::new(texts.get(name), &format!("arr = {values}"), expected)
    })
    .into();
    let limits = limits::detect(&signature, CONSTRAINTS);
    let judge = Judge {
        format_version: FORMAT,
        time_limit_ms: DEFAULT_TIME_LIMIT_MS,
        cases: cases(&limits),
        limits,
        seed: SEED,
        reference: Some(Reference {
            language: Language::Java,
            code: sample_code(Language::Java).into(),
        }),
        // Sin huella, el ejemplo se daría por anticuado y habría que preparar otra vez sus casos.
        fingerprint: judge::fingerprint(&signature, CONSTRAINTS).unwrap_or_default(),
    };
    session.signature = Some(signature);
    (session, judge)
}

/// Al azar casi nunca sale una progresión: un tercio lo son, desordenadas, y otro tercio lo sería salvo por un valor.
fn cases(limits: &[limits::Limits]) -> Vec<JudgeCase> {
    let mut inputs = Inputs::new(limits, SEED);
    let general: Vec<_> = shares(DEFAULT_COUNT)
        .into_iter()
        .flat_map(|(group, count)| inputs.take(group, count))
        .collect();
    let mut random = Random::new(SEED);
    let mut cases: Vec<(usize, String, bool)> = Vec::with_capacity(general.len());
    for (i, input) in general.into_iter().enumerate() {
        if i % 3 == 0 {
            let values = values_of(&input.text);
            cases.push((values.len(), input.text, is_progression(&values)));
            continue;
        }
        let size = match i % 9 {
            1 | 2 => 1_000,
            _ => 3 + random.next_int(30) as i64,
        };
        let widest = (2 * MAX_VALUE / size).min(2_000);
        let step = random.next_int(widest as i32 + 1) as i64;
        let first = random.next_int((2 * MAX_VALUE - step * size) as i32) as i64 - MAX_VALUE;
        let mut values: Vec<i64> = (0..size).map(|k| first + step * k).collect();
        for k in (1..values.len()).rev() {
            values.swap(k, random.next_int(k as i32 + 1) as usize);
        }
        if i % 3 == 2 {
            let at = random.next_int(size as i32) as usize;
            values[at] += if values[at] < MAX_VALUE { 1 } else { -1 };
        }
        let list: Vec<String> = values.iter().map(i64::to_string).collect();
        let text = format!("arr = [{}]", list.join(","));
        cases.push((values.len(), text, is_progression(&values)));
    }
    cases.sort_by_key(|(size, ..)| *size);
    cases
        .into_iter()
        .map(|(_, input, expected)| JudgeCase {
            input,
            expected: Some(expected.to_string()),
        })
        .collect()
}

fn values_of(text: &str) -> Vec<i64> {
    text.split(|c: char| c != '-' && !c.is_ascii_digit())
        .filter_map(|number| number.parse().ok())
        .collect()
}

fn is_progression(values: &[i64]) -> bool {
    let mut sorted = values.to_vec();
    sorted.sort_unstable();
    sorted.windows(3).all(|w| w[2] - w[1] == w[1] - w[0])
}
