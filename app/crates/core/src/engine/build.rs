//! Crear los casos juez: se generan las entradas y la solución de referencia calcula lo esperado.

use std::ops::ControlFlow;
use std::time::Duration;

use super::diagnostics::Diagnostic;
use super::error::EngineError;
use super::program::{Call, CallStatus, Program, ProgramError, RunEnd};
use super::{CaseStatus, Engine, Environment, Language, RUN_TIMEOUT, Suite};
use crate::json;
use crate::judge::{
    self, FORMAT, Judge, JudgeCase, MAX_TIME_LIMIT_MS, MIN_TIME_LIMIT_MS, Reference,
};
use crate::judge_cases::{Input, Inputs, MAX_COUNT, MIN_COUNT, shares};
use crate::limits::{self, Invalid, Limits, Reason};
use crate::problem::{Signature, SignatureError, TestCase};
use crate::process::Cancel;
use crate::typed;

/// La referencia puede ser lenta: solo tiene que ser correcta.
pub const REFERENCE_LIMIT: Duration = Duration::from_secs(10);
/// Veces que se sustituye una entrada que la referencia rechaza.
const REPLACEMENTS: usize = 10;
/// Tras estos excesos seguidos, los casos restantes, que son mayores, tampoco van a llegar.
const TIMEOUTS_IN_A_ROW: usize = 3;
const MAX_BYTES: usize = 64 * 1024 * 1024;

pub struct Request<'a> {
    pub class_name: &'a str,
    pub method: &'a str,
    pub signature: &'a Signature,
    pub constraints: &'a str,
    pub limits: Vec<Limits>,
    pub count: usize,
    pub seed: i64,
    pub time_limit_ms: u64,
    pub reference: Reference,
    /// Tiempo por caso de la referencia, normalmente [`REFERENCE_LIMIT`].
    pub reference_limit: Duration,
    /// Los casos del usuario: la referencia tiene que acertar los que tengan esperado.
    pub own_cases: &'a [TestCase],
    /// Lenguaje de los casos escritos como expresión.
    pub own_language: Language,
}

#[derive(Debug)]
pub enum BuildError {
    Limits(Invalid),
    Compile {
        output: String,
        diagnostics: Vec<Diagnostic>,
    },
    /// La referencia falla un caso del usuario.
    OwnCase {
        name: String,
        expected: String,
        actual: String,
    },
    /// La referencia lanzó una excepción que no es `IllegalArgumentException`.
    Crash {
        input: String,
        message: String,
    },
    /// La referencia no aceptó ninguna entrada.
    Rejected,
    Cancelled,
    Internal(EngineError),
}

#[derive(Clone, Debug)]
pub struct Built {
    pub judge: Judge,
    pub requested: usize,
    /// Entradas que la referencia rechazó.
    pub discarded: usize,
    /// Se quitaron casos grandes para no pasar del tamaño máximo del archivo.
    pub reduced: bool,
}

impl Built {
    /// Menos del 80 % de los casos comprueba la respuesta.
    pub fn low_coverage(&self) -> bool {
        self.judge.timing_only() * 5 > self.judge.cases.len()
    }
}

impl From<Invalid> for BuildError {
    fn from(invalid: Invalid) -> Self {
        Self::Limits(invalid)
    }
}

impl From<Reason> for BuildError {
    fn from(reason: Reason) -> Self {
        Self::Limits(reason.into())
    }
}

impl From<SignatureError> for BuildError {
    fn from(error: SignatureError) -> Self {
        Self::Internal(error.into())
    }
}

impl From<ProgramError> for BuildError {
    fn from(error: ProgramError) -> Self {
        match error {
            ProgramError::Compile {
                output,
                diagnostics,
            } => Self::Compile {
                output,
                diagnostics,
            },
            ProgramError::Cancelled => Self::Cancelled,
            ProgramError::Internal(error) => Self::Internal(error),
        }
    }
}

impl Engine {
    /// `env` es el de la referencia. No guarda nada: un fallo deja intacto el juez anterior.
    ///
    /// # Errors
    /// Si los límites, la cantidad o el tiempo no valen, si la referencia no compila, falla un caso del usuario, lanza
    /// una excepción o rechaza todas las entradas, si se cancela, o si falla el propio motor.
    pub fn build_judge(
        &self,
        request: &Request,
        env: Environment,
        cancel: &Cancel,
        mut progress: impl FnMut(usize, usize),
    ) -> Result<Built, BuildError> {
        limits::validate(&request.limits, request.signature)?;
        if !(MIN_COUNT..=MAX_COUNT).contains(&request.count) {
            return Err(Reason::Count.into());
        }
        if !(MIN_TIME_LIMIT_MS..=MAX_TIME_LIMIT_MS).contains(&request.time_limit_ms) {
            return Err(Reason::Time.into());
        }
        progress(0, request.count);
        let mut program = self.program(
            &request.reference.code,
            request.class_name,
            request.method,
            request.signature,
            env,
            cancel,
        )?;
        self.check_own_cases(&mut program, request, env, cancel)?;

        let mut inputs = Inputs::new(&request.limits, request.seed);
        let mut pending: Vec<Input> = shares(request.count)
            .into_iter()
            .flat_map(|(group, count)| inputs.take(group, count))
            .collect();
        let mut done: Vec<(Input, Option<String>)> = Vec::with_capacity(request.count);
        let mut discarded = 0;
        for round in 0..=REPLACEMENTS {
            pending.sort_by_key(|input| input.weight);
            let rejected = {
                let before = done.len();
                let (answers, rejected) =
                    answers(&mut program, &pending, request, cancel, |count| {
                        progress(before + count, request.count);
                    })?;
                let asked = std::mem::take(&mut pending);
                let mut groups = Vec::new();
                for (i, (input, answer)) in asked.into_iter().zip(answers).enumerate() {
                    if rejected.contains(&i) {
                        groups.push(input.group);
                    } else {
                        done.push((input, answer));
                    }
                }
                groups
            };
            discarded += rejected.len();
            if rejected.is_empty() || round == REPLACEMENTS {
                break;
            }
            inputs.related = true;
            pending = rejected
                .into_iter()
                .flat_map(|group| inputs.take(group, 1))
                .collect();
        }
        if discarded > 0 {
            // Hay entradas no válidas, y de las que agotaron el tiempo no se sabe si lo son: culparían a una solución
            // correcta.
            let before = done.len();
            done.retain(|(_, answer)| answer.is_some());
            discarded += before - done.len();
        }
        if done.is_empty() {
            return Err(BuildError::Rejected);
        }
        done.sort_by_key(|(input, _)| input.weight);
        let mut cases: Vec<JudgeCase> = done
            .into_iter()
            .map(|(input, expected)| JudgeCase {
                input: input.text,
                expected,
            })
            .collect();
        let mut reduced = inputs.reduced;
        let size =
            |case: &JudgeCase| case.input.len() + case.expected.as_ref().map_or(0, String::len);
        let mut bytes: usize = cases.iter().map(size).sum();
        while bytes > MAX_BYTES
            && let Some(largest) = cases.pop()
        {
            bytes -= size(&largest);
            reduced = true;
        }
        let fingerprint = judge::fingerprint(request.signature, request.constraints)
            .map_err(|error| BuildError::Internal(error.into()))?;
        Ok(Built {
            requested: request.count,
            discarded,
            reduced,
            judge: Judge {
                format_version: FORMAT,
                time_limit_ms: request.time_limit_ms,
                limits: request.limits.clone(),
                seed: request.seed,
                reference: Some(request.reference.clone()),
                fingerprint,
                cases,
            },
        })
    }

    fn check_own_cases(
        &self,
        program: &mut Program,
        request: &Request,
        env: Environment,
        cancel: &Cancel,
    ) -> Result<(), BuildError> {
        let wrong = |case: &TestCase, actual: String| BuildError::OwnCase {
            name: case.name.clone(),
            expected: case.expected.clone(),
            actual,
        };
        let known = |case: &&TestCase| case.has_expected && case.data;
        let own: Vec<&TestCase> = request.own_cases.iter().filter(known).collect();
        for case in &own {
            typed::validate(request.signature, &case.input, Some(&case.expected))
                .map_err(|error| wrong(case, error.message(self.texts)))?;
        }
        let inputs: Vec<&str> = own.iter().map(|case| case.input.as_str()).collect();
        let kind = typed::result_type(request.signature)?;
        let mut failed = None;
        let end = program.run(&inputs, request.reference_limit, true, cancel, |call| {
            let case = own[call.index];
            let same = call.actual.as_ref().is_some_and(|actual| {
                json::parse(&case.expected)
                    .is_ok_and(|expected| typed::equal(actual, &expected, kind).unwrap_or(false))
            });
            if same {
                return ControlFlow::Continue(());
            }
            failed = Some(wrong(case, self.outcome(&call, request.reference_limit)));
            ControlFlow::Break(())
        })?;
        if let Some(failed) = failed {
            return Err(failed);
        }
        if end == RunEnd::Cancelled {
            return Err(BuildError::Cancelled);
        }

        // Los casos escritos como expresión solo valen en el lenguaje de la sesión.
        let code = |case: &&TestCase| case.has_expected && !case.data;
        let own: Vec<TestCase> = request.own_cases.iter().filter(code).cloned().collect();
        if own.is_empty() || request.own_language != request.reference.language {
            return Ok(());
        }
        let suite = Suite {
            source: &request.reference.code,
            class_name: request.class_name,
            method: request.method,
            signature: None,
            cases: &own,
        };
        let report = self.run_all(&suite, RUN_TIMEOUT, env, cancel, |_| {});
        if cancel.is_cancelled() {
            return Err(BuildError::Cancelled);
        }
        if !report.compiled {
            return Err(BuildError::Compile {
                output: report.compile_output,
                diagnostics: report.diagnostics,
            });
        }
        let failed = report
            .results
            .iter()
            .find(|r| r.status != CaseStatus::Passed);
        failed.map_or(Ok(()), |r| {
            let actual = [&r.actual, &r.message].map(|s| s.trim()).join(" ");
            Err(wrong(&own[r.index], actual.trim().to_owned()))
        })
    }

    /// La respuesta de la referencia, o por qué no la hubo.
    fn outcome(&self, call: &Call, limit: Duration) -> String {
        match (&call.actual, call.status) {
            (Some(actual), _) => json::write_line(actual),
            (None, CallStatus::Timeout) => self.texts.format(
                "engine.timeout",
                &[crate::i18n::Arg::Int(limit.as_millis() as i64)],
            ),
            _ => call.message.clone(),
        }
    }
}

/// La respuesta a cada entrada (`None` si no llegó a tiempo) y cuáles rechazó la referencia.
fn answers(
    program: &mut Program,
    inputs: &[Input],
    request: &Request,
    cancel: &Cancel,
    mut progress: impl FnMut(usize),
) -> Result<(Vec<Option<String>>, Vec<usize>), BuildError> {
    let texts: Vec<&str> = inputs.iter().map(|input| input.text.as_str()).collect();
    let kind = typed::result_type(request.signature)?;
    let mut found = vec![None; inputs.len()];
    let mut rejected = Vec::new();
    let mut crash = None;
    let mut late = 0;
    let end = program.run(&texts, request.reference_limit, true, cancel, |call| {
        late = if call.status == CallStatus::Timeout {
            late + 1
        } else {
            0
        };
        match (call.status, &call.actual) {
            (CallStatus::Ok, Some(actual)) if typed::validate_value(actual, kind).is_ok() => {
                found[call.index] = Some(json::write_line(actual));
            }
            (CallStatus::Timeout, _) => {}
            (CallStatus::Invalid, _) => rejected.push(call.index),
            (_, actual) => {
                let message = actual
                    .as_ref()
                    .map_or(call.message.clone(), json::write_line);
                crash = Some(BuildError::Crash {
                    input: inputs[call.index].text.clone(),
                    message,
                });
                return ControlFlow::Break(());
            }
        }
        progress(call.index + 1 - rejected.len());
        if late == TIMEOUTS_IN_A_ROW {
            ControlFlow::Break(())
        } else {
            ControlFlow::Continue(())
        }
    })?;
    match crash {
        Some(crash) => Err(crash),
        None if end == RunEnd::Cancelled => Err(BuildError::Cancelled),
        None => Ok((found, rejected)),
    }
}
