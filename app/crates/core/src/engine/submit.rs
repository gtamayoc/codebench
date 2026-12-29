//! Enviar una solución: se prueba con los casos juez hasta el primer fallo y se da un veredicto.

use std::ops::ControlFlow;
use std::time::Duration;

use serde::{Deserialize, Serialize};

use super::Engine;
use super::diagnostics::Diagnostic;
use super::program::{Call, CallStatus, ProgramError, RunEnd};
use super::{Environment, typed};
use crate::json;
use crate::judge::Judge;
use crate::problem::Signature;
use crate::process::Cancel;

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Verdict {
    Accepted,
    WrongAnswer,
    TimeLimit,
    MemoryLimit,
    RuntimeError,
    CompileError,
    /// Se detuvo: no hay veredicto.
    Stopped,
    /// No se pudo probar por un problema ajeno a la solución.
    InternalError,
}

impl Verdict {
    /// El nombre con el que se guarda.
    pub fn name(self) -> &'static str {
        match self {
            Verdict::Accepted => "ACCEPTED",
            Verdict::WrongAnswer => "WRONG_ANSWER",
            Verdict::TimeLimit => "TIME_LIMIT",
            Verdict::MemoryLimit => "MEMORY_LIMIT",
            Verdict::RuntimeError => "RUNTIME_ERROR",
            Verdict::CompileError => "COMPILE_ERROR",
            Verdict::Stopped => "STOPPED",
            Verdict::InternalError => "INTERNAL_ERROR",
        }
    }
}

/// El primer caso que no se superó.
#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct FailedCase {
    pub index: usize,
    pub input: String,
    pub expected: Option<String>,
    pub actual: Option<String>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Submission {
    pub verdict: Verdict,
    pub passed: usize,
    pub total: usize,
    /// Cuántos del total solo comprueban el tiempo.
    pub timing_only: usize,
    pub time_limit_ms: u64,
    pub slowest_nanos: u64,
    pub total_nanos: u64,
    pub compile_nanos: u64,
    /// La mayor memoria medida, o -1.
    pub heap_used_bytes: i64,
    pub failed: Option<FailedCase>,
    /// La excepción, los errores del compilador o el problema interno.
    pub message: String,
    pub diagnostics: Vec<Diagnostic>,
    /// Procesos de ejecución usados.
    pub launches: usize,
}

impl Engine {
    #[expect(
        clippy::too_many_arguments,
        reason = "submit recibe el código, la clase, el método, la firma, el juez y el entorno, que cada comando de Tauri obtiene por separado"
    )]
    pub fn submit(
        &self,
        source: &str,
        class_name: &str,
        method: &str,
        signature: &Signature,
        judge: &Judge,
        env: Environment,
        cancel: &Cancel,
        mut progress: impl FnMut(usize),
    ) -> Submission {
        let mut result = Submission {
            verdict: Verdict::Accepted,
            passed: 0,
            total: judge.cases.len(),
            timing_only: judge.timing_only(),
            time_limit_ms: judge.time_limit_ms,
            slowest_nanos: 0,
            total_nanos: 0,
            compile_nanos: 0,
            heap_used_bytes: -1,
            failed: None,
            message: String::new(),
            diagnostics: Vec::new(),
            launches: 0,
        };
        let kind = match typed::result_type(signature) {
            Ok(kind) => kind,
            Err(error) => {
                result.verdict = Verdict::InternalError;
                result.message = error.message(self.texts);
                return result;
            }
        };
        let inputs: Vec<&str> = judge.cases.iter().map(|c| c.input.as_str()).collect();
        let on_call = |call: Call| {
            let case = &judge.cases[call.index];
            result.slowest_nanos = result.slowest_nanos.max(call.nanos);
            result.total_nanos += call.nanos;
            result.heap_used_bytes = result.heap_used_bytes.max(call.heap_used_bytes);
            let verdict = match (call.status, &call.actual, &case.expected) {
                (CallStatus::Timeout, ..) => Verdict::TimeLimit,
                (CallStatus::Memory, ..) => Verdict::MemoryLimit,
                (CallStatus::Ok, Some(actual), Some(expected)) => {
                    let same = json::parse(expected)
                        .is_ok_and(|e| typed::equal(actual, &e, kind).unwrap_or(false));
                    if same {
                        Verdict::Accepted
                    } else {
                        Verdict::WrongAnswer
                    }
                }
                (CallStatus::Ok, ..) => Verdict::Accepted,
                _ => Verdict::RuntimeError,
            };
            if verdict == Verdict::Accepted {
                result.passed += 1;
                progress(result.passed);
                return ControlFlow::Continue(());
            }
            result.verdict = verdict;
            result.message = call.message;
            result.failed = Some(FailedCase {
                index: call.index,
                input: case.input.clone(),
                expected: case.expected.clone(),
                actual: call.actual.as_ref().map(json::write_line),
            });
            ControlFlow::Break(())
        };
        let limit = Duration::from_millis(judge.time_limit_ms);
        let mut spent = (0, 0);
        let end = self
            .program(source, class_name, method, signature, env, cancel)
            .and_then(|mut program| {
                let end = program.run(&inputs, limit, false, cancel, on_call);
                spent = (program.compile_nanos, program.launches);
                end
            });
        (result.compile_nanos, result.launches) = spent;
        match end {
            Ok(RunEnd::Cancelled) | Err(ProgramError::Cancelled) => {
                result.verdict = Verdict::Stopped;
                result.failed = None;
            }
            Err(ProgramError::Compile {
                output,
                diagnostics,
            }) => {
                result.verdict = Verdict::CompileError;
                result.message = output;
                result.diagnostics = diagnostics;
            }
            Err(ProgramError::Internal(error)) => {
                result.verdict = Verdict::InternalError;
                result.failed = None;
                result.message = self.explain(&error);
            }
            Ok(RunEnd::Finished | RunEnd::Stopped) => {}
        }
        result
    }
}

#[cfg(test)]
mod tests {
    use std::iter;

    use super::Verdict;

    /// La siguiente variante. Si se añade otra, no compila hasta que esté aquí.
    fn next(verdict: Verdict) -> Option<Verdict> {
        match verdict {
            Verdict::Accepted => Some(Verdict::WrongAnswer),
            Verdict::WrongAnswer => Some(Verdict::TimeLimit),
            Verdict::TimeLimit => Some(Verdict::MemoryLimit),
            Verdict::MemoryLimit => Some(Verdict::RuntimeError),
            Verdict::RuntimeError => Some(Verdict::CompileError),
            Verdict::CompileError => Some(Verdict::Stopped),
            Verdict::Stopped => Some(Verdict::InternalError),
            Verdict::InternalError => None,
        }
    }

    #[test]
    fn el_nombre_de_cada_veredicto_es_el_que_se_guarda() {
        for verdict in iter::successors(Some(Verdict::Accepted), |verdict| next(*verdict)) {
            let saved = serde_json::to_string(&verdict).unwrap();
            assert_eq!(saved, format!("\"{}\"", verdict.name()));
        }
    }
}
