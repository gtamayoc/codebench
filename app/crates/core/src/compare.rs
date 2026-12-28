//! Compara versiones de la solución: cada una se ejecuta varias veces con los mismos casos, lenguaje y JDK.
//! El tiempo de una repetición es la suma de sus casos; la memoria, el mayor heap de un caso.

use std::time::Duration;

use serde::Serialize;

use crate::engine::{CaseStatus, Engine, Environment, Suite};
use crate::i18n::Texts;
use crate::process::Cancel;

pub const REPETITIONS: usize = 5;
/// Diferencias de memoria menores que esta no distinguen nada.
const MEMORY_TIE_MB: f64 = 0.05;

/// Sin mediciones, todos los valores son NaN (en JSON, `null`).
#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
pub struct Summary {
    pub median: f64,
    pub min: f64,
    pub max: f64,
    /// Desviación muestral (n - 1); 0 con una sola medición.
    pub stddev: f64,
}

pub fn summarize(values: &[f64]) -> Summary {
    let n = values.len();
    if n == 0 {
        let nan = f64::NAN;
        return Summary {
            median: nan,
            min: nan,
            max: nan,
            stddev: nan,
        };
    }
    let mut sorted = values.to_vec();
    sorted.sort_by(f64::total_cmp);
    let median = if n % 2 == 1 {
        sorted[n / 2]
    } else {
        (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    };
    let mean = sorted.iter().sum::<f64>() / n as f64;
    let squares: f64 = sorted.iter().map(|v| (v - mean) * (v - mean)).sum();
    Summary {
        median,
        min: sorted[0],
        max: sorted[n - 1],
        stddev: if n > 1 {
            (squares / (n - 1) as f64).sqrt()
        } else {
            0.0
        },
    }
}

/// Número con `decimals` decimales redondeando 0,5 hacia fuera sobre su escritura decimal, como `String.format`.
pub fn format_decimal(value: f64, decimals: usize) -> String {
    if !value.is_finite() {
        return "—".into();
    }
    let written = format!("{}", value.abs());
    let (integer, fraction) = written.split_once('.').unwrap_or((&written, ""));
    let mut digits: Vec<u8> = integer
        .bytes()
        .chain(
            fraction
                .bytes()
                .chain(std::iter::repeat(b'0'))
                .take(decimals),
        )
        .collect();
    if fraction
        .as_bytes()
        .get(decimals)
        .is_some_and(|&d| d >= b'5')
    {
        let mut i = digits.len();
        loop {
            if i == 0 {
                digits.insert(0, b'1');
                break;
            }
            i -= 1;
            if digits[i] == b'9' {
                digits[i] = b'0';
            } else {
                digits[i] += 1;
                break;
            }
        }
    }
    let split = digits.len() - decimals;
    let mut out = String::from(if value.is_sign_negative() { "-" } else { "" });
    out.extend(digits[..split].iter().map(|&d| char::from(d)));
    if decimals > 0 {
        out.push('.');
        out.extend(digits[split..].iter().map(|&d| char::from(d)));
    }
    out
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Row {
    pub name: String,
    pub compiled: bool,
    /// Primera línea del error si no compila.
    pub message: String,
    pub runtime_ms: Summary,
    pub memory_mb: Summary,
    pub passed: usize,
    pub total: usize,
}

impl Engine {
    /// Ejecuta `suite` (con el código de esta versión) `repetitions` veces.
    pub fn compare(
        &self,
        name: &str,
        suite: &Suite,
        repetitions: usize,
        timeout: Duration,
        env: Environment,
        cancel: &Cancel,
    ) -> Row {
        let (mut times, mut memories) = (Vec::new(), Vec::new());
        let mut passed = 0;
        let row = |compiled, message, times: &[f64], memories: &[f64], passed| Row {
            name: name.to_owned(),
            compiled,
            message,
            runtime_ms: summarize(times),
            memory_mb: summarize(memories),
            passed,
            total: suite.cases.len(),
        };
        for _ in 0..repetitions {
            if cancel.is_cancelled() {
                break;
            }
            let report = self.run_all(suite, timeout, env, cancel, |_| {});
            if !report.compiled {
                let first = report
                    .compile_output
                    .lines()
                    .map(str::trim)
                    .find(|l| !l.is_empty());
                let message = first.unwrap_or_else(|| self.texts().get("status.compileError"));
                return row(false, message.to_owned(), &times, &memories, 0);
            }
            passed = report
                .results
                .iter()
                .filter(|r| r.status == CaseStatus::Passed)
                .count();
            times.push(
                report
                    .results
                    .iter()
                    .map(|r| r.run_nanos as f64 / 1e6)
                    .sum(),
            );
            let memory = report.results.iter().filter(|r| r.heap_used_bytes >= 0);
            memories.push(memory.fold(0.0f64, |max, r| {
                max.max(r.heap_used_bytes as f64 / (1024.0 * 1024.0))
            }));
        }
        row(true, String::new(), &times, &memories, passed)
    }
}

/// «Más rápida» y «Menos memoria» según las medianas.
pub fn verdicts(rows: &[Row], texts: Texts) -> Vec<String> {
    let best = |value: fn(&Row) -> f64| {
        // Una fila sin medidas tiene medianas NaN: con NaN ninguna comparación gana, así que no entra.
        let compiled = rows
            .iter()
            .enumerate()
            .filter(|(_, r)| r.compiled && value(r).is_finite());
        compiled.fold(None, |best: Option<usize>, (i, row)| match best {
            Some(b) if value(row) >= value(&rows[b]) => Some(b),
            _ => Some(i),
        })
    };
    let fastest = best(|r| r.runtime_ms.median);
    let leanest = best(|r| r.memory_mb.median);
    let memory = |r: &Row| r.memory_mb.median;
    let compiled: Vec<&Row> = rows.iter().filter(|r| r.compiled).collect();
    let memory_tie = compiled.len() >= 2
        && leanest.is_some_and(|l| {
            let max = compiled.iter().map(|r| memory(r)).fold(f64::MIN, f64::max);
            max - memory(&rows[l]) < MEMORY_TIE_MB
        });
    rows.iter()
        .enumerate()
        .map(|(i, row)| {
            if !row.compiled {
                return texts.get("status.compileError").to_owned();
            }
            let mut tags = Vec::new();
            if fastest == Some(i) {
                tags.push(texts.get("verdict.fastest"));
            }
            if leanest == Some(i) && !memory_tie {
                tags.push(texts.get("verdict.leanest"));
            }
            tags.join(" · ")
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn measured(name: &str, runtime_ms: &[f64]) -> Row {
        Row {
            name: name.to_owned(),
            compiled: true,
            message: String::new(),
            runtime_ms: summarize(runtime_ms),
            memory_mb: summarize(&[1.0]),
            passed: 1,
            total: 1,
        }
    }

    #[test]
    fn a_row_without_measurements_does_not_change_the_verdicts() {
        let (a, c) = (measured("A", &[5.0]), measured("C", &[10.0]));
        let without = verdicts(&[a.clone(), c.clone()], Texts::new("es"));
        let with_empty = verdicts(&[a, measured("B", &[]), c], Texts::new("es"));
        assert_eq!(vec![with_empty[0].clone(), with_empty[2].clone()], without);
    }
}
