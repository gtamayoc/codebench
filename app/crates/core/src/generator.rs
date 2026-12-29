//! Generador de casos de datos (`CaseGenerator` de Java): con la misma firma, semilla y límites salen exactamente
//! las mismas entradas que en la app Java.

use std::fmt;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use uuid::Uuid;

use crate::engine::{CaseStatus, TestReport};
use crate::i18n::{Arg, Texts};
use crate::language::Language;
use crate::problem::{ParamKind, Signature, TestCase};

pub const MAX_COUNT: i32 = 50;
pub const MAX_SIZE: i32 = 1000;
pub const MAX_ABS_VALUE: i32 = 1_000_000_000;

/// Tipos de arreglo. El orden de declaración es el orden de sorteo.
#[derive(Clone, Copy, Debug, PartialEq, PartialOrd, Eq, Ord, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Kind {
    Random,
    Sorted,
    Reversed,
    Repeated,
    Signs,
    Extreme,
}

impl Kind {
    pub fn text_key(self) -> &'static str {
        match self {
            Kind::Random => "gen.kind.random",
            Kind::Sorted => "gen.kind.sorted",
            Kind::Reversed => "gen.kind.reversed",
            Kind::Repeated => "gen.kind.repeated",
            Kind::Signs => "gen.kind.signs",
            Kind::Extreme => "gen.kind.extreme",
        }
    }
}

/// Por qué no se puede generar.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Error {
    /// La firma no es solo de enteros y arreglos de enteros.
    Unsupported,
    Kinds,
    Count,
    Size,
    /// Un mínimo supera a su máximo.
    Order,
    Value,
}

impl Error {
    /// La clave del aviso en `app/i18n`.
    pub fn text_key(self) -> &'static str {
        match self {
            Self::Unsupported => "gen.unsupported",
            Self::Kinds => "gen.error.kinds",
            Self::Count => "gen.error.count",
            Self::Size => "gen.error.size",
            Self::Order => "gen.error.order",
            Self::Value => "gen.error.value",
        }
    }
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.text_key())
    }
}

impl std::error::Error for Error {}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Settings {
    pub seed: i64,
    pub count: i32,
    pub min_size: i32,
    pub max_size: i32,
    pub min_value: i32,
    pub max_value: i32,
    pub kinds: Vec<Kind>,
}

impl Settings {
    /// Comprueba lo que se pide.
    ///
    /// # Errors
    /// El primer límite que no vale, en el orden de `CaseGenerator.validate`.
    pub fn validate(&self) -> Result<(), Error> {
        if self.kinds.is_empty() {
            return Err(Error::Kinds);
        }
        if self.count < 1 || self.count > MAX_COUNT {
            return Err(Error::Count);
        }
        if self.min_size < 1 || self.max_size > MAX_SIZE {
            return Err(Error::Size);
        }
        if self.min_size > self.max_size {
            return Err(Error::Order);
        }
        // `Math.abs(Integer.MIN_VALUE)` de Java es negativo y no supera el máximo: se admite igual.
        if self.min_value.wrapping_abs() > MAX_ABS_VALUE
            || self.max_value.wrapping_abs() > MAX_ABS_VALUE
        {
            return Err(Error::Value);
        }
        if self.min_value > self.max_value {
            return Err(Error::Order);
        }
        Ok(())
    }
}

/// Solo se generan firmas de enteros y arreglos de enteros.
///
/// # Errors
/// [`Error::Unsupported`] si no hay firma, si no tiene parámetros o si alguno es de otro tipo.
pub fn supports(signature: Option<&Signature>) -> Result<(), Error> {
    let signature = signature.ok_or(Error::Unsupported)?;
    parameters(signature).map(drop)
}

/// Lo que hay que generar para un parámetro.
#[derive(Clone, Copy)]
enum Wanted {
    Number,
    Array,
}

fn parameters(signature: &Signature) -> Result<Vec<(&String, Wanted)>, Error> {
    if signature.names.is_empty() {
        return Err(Error::Unsupported);
    }
    let parameters = signature.names.iter().zip(&signature.types);
    parameters
        .map(|(name, kind)| match kind {
            ParamKind::Int => Ok((name, Wanted::Number)),
            ParamKind::IntArray => Ok((name, Wanted::Array)),
            ParamKind::Boolean
            | ParamKind::String
            | ParamKind::BooleanArray
            | ParamKind::StringArray
            | ParamKind::ListNode
            | ParamKind::TreeNode => Err(Error::Unsupported),
        })
        .collect()
}

/// `java.util.Random`.
pub struct Random(u64);

impl Random {
    const MASK: u64 = (1 << 48) - 1;
    const MULTIPLIER: u64 = 0x5_DEEC_E66D;

    pub fn new(seed: i64) -> Self {
        Self((seed as u64 ^ Self::MULTIPLIER) & Self::MASK)
    }

    fn next(&mut self, bits: u32) -> i32 {
        self.0 = self.0.wrapping_mul(Self::MULTIPLIER).wrapping_add(0xB) & Self::MASK;
        (self.0 >> (48 - bits)) as i32
    }

    /// `bound` positivo.
    pub fn next_int(&mut self, bound: i32) -> i32 {
        let mut r = self.next(31);
        let m = bound - 1;
        if bound & m == 0 {
            return ((i64::from(bound) * i64::from(r)) >> 31) as i32;
        }
        let mut u = r;
        loop {
            r = u % bound;
            // El desbordamiento delata un tramo incompleto: se vuelve a sortear.
            if u.wrapping_sub(r).wrapping_add(m) >= 0 {
                return r;
            }
            u = self.next(31);
        }
    }

    pub fn next_boolean(&mut self) -> bool {
        self.next(1) != 0
    }

    pub fn next_double(&mut self) -> f64 {
        let high = i64::from(self.next(26)) << 27;
        (high + i64::from(self.next(27))) as f64 * (1.0 / (1u64 << 53) as f64)
    }

    /// Entero uniforme en `[min, max]`.
    fn in_range(&mut self, min: i32, max: i32) -> i32 {
        let span = i64::from(max) - i64::from(min) + 1;
        (i64::from(min) + (self.next_double() * span as f64).floor() as i64) as i32
    }
}

/// Identificador corto de una revisión del código: cambia si cambia el código.
pub fn revision_of(code: &str) -> String {
    let digest = Sha256::digest(code.as_bytes());
    digest
        .iter()
        .take(4)
        .map(|byte| format!("{byte:02x}"))
        .collect()
}

/// Los casos sin resultado esperado: lo calculará la referencia.
///
/// # Errors
/// Los de [`supports`] y [`Settings::validate`].
pub fn generate(
    settings: &Settings,
    signature: &Signature,
    reference_name: &str,
    reference_code: &str,
    texts: Texts,
) -> Result<Vec<TestCase>, Error> {
    let wanted = parameters(signature)?;
    settings.validate()?;
    let mut rng = Random::new(settings.seed);
    let mut kinds = settings.kinds.clone();
    kinds.sort_unstable();
    kinds.dedup();
    let seed = settings.seed.to_string();
    let limits = [
        settings.min_size,
        settings.max_size,
        settings.min_value,
        settings.max_value,
    ]
    .map(|n| n.to_string());
    let revision = revision_of(reference_code);
    let mut provenance_args = vec![Arg::Text(&seed)];
    provenance_args.extend(limits.iter().map(|s| Arg::Text(s)));
    provenance_args.extend([Arg::Text(reference_name), Arg::Text(&revision)]);
    let provenance = texts.format("gen.provenance", &provenance_args);

    let cases = (1..=settings.count).map(|number| {
        let kind = kinds[rng.next_int(kinds.len() as i32) as usize];
        let parameters: Vec<String> = wanted
            .iter()
            .map(|(name, wanted)| {
                let value = match wanted {
                    Wanted::Number => rng
                        .in_range(settings.min_value, settings.max_value)
                        .to_string(),
                    Wanted::Array => {
                        let items: Vec<String> = build(kind, &mut rng, settings)
                            .iter()
                            .map(i32::to_string)
                            .collect();
                        format!("[{}]", items.join(","))
                    }
                };
                format!("{name} = {value}")
            })
            .collect();
        let number = number.to_string();
        let label = texts.get(kind.text_key());
        TestCase {
            id: Uuid::new_v4().to_string(),
            name: texts.format(
                "gen.caseName",
                &[Arg::Text(label), Arg::Text(&seed), Arg::Text(&number)],
            ),
            input: parameters.join(", "),
            expected: String::new(),
            example: false,
            data: true,
            has_expected: false,
            language: Language::Java,
            provenance: provenance.clone(),
        }
    });
    Ok(cases.collect())
}

/// Con los resultados de la referencia, pone el esperado. Devuelve cuántos casos quedaron sin él.
pub fn fill_expected(cases: &mut [TestCase], report: &TestReport) -> usize {
    let mut filled = 0;
    for result in &report.results {
        // Sin esperado nada puede aprobarse: un caso que se ejecutó bien sale como «fallado».
        if result.status == CaseStatus::Failed
            && let Some(case) = cases.get_mut(result.index)
        {
            case.expected = result.actual.clone();
            case.has_expected = true;
            filled += 1;
        }
    }
    report.results.len() - filled
}

fn build(kind: Kind, rng: &mut Random, s: &Settings) -> Vec<i32> {
    let size = if kind == Kind::Extreme {
        if rng.next_boolean() {
            s.min_size
        } else {
            s.max_size
        }
    } else {
        s.min_size + rng.next_int(s.max_size - s.min_size + 1)
    } as usize;
    let value = |rng: &mut Random| rng.in_range(s.min_value, s.max_value);
    match kind {
        Kind::Random | Kind::Sorted | Kind::Reversed => {
            let mut values: Vec<i32> = (0..size).map(|_| value(rng)).collect();
            if kind != Kind::Random {
                values.sort_unstable();
            }
            if kind == Kind::Reversed {
                values.reverse();
            }
            values
        }
        // Pocos valores distintos: fuerza duplicados.
        Kind::Repeated => {
            let pool: Vec<i32> = (0..2 + rng.next_int(2)).map(|_| value(rng)).collect();
            (0..size)
                .map(|_| pool[rng.next_int(pool.len() as i32) as usize])
                .collect()
        }
        // Negativos y positivos alternados (si el rango lo permite) y después barajados.
        Kind::Signs => {
            let mut values: Vec<i32> = (0..size)
                .map(|i| {
                    if i % 2 == 0 && s.min_value < 0 {
                        rng.in_range(s.min_value, s.max_value.min(-1))
                    } else if i % 2 == 1 && s.max_value > 0 {
                        rng.in_range(s.min_value.max(1), s.max_value)
                    } else {
                        value(rng)
                    }
                })
                .collect();
            for i in (1..values.len()).rev() {
                let j = rng.next_int(i as i32 + 1) as usize;
                values.swap(i, j);
            }
            values
        }
        // Solo los límites del rango.
        Kind::Extreme => (0..size)
            .map(|_| {
                if rng.next_boolean() {
                    s.min_value
                } else {
                    s.max_value
                }
            })
            .collect(),
    }
}
