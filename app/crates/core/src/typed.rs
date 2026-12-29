//! Entradas tipadas `nombre = valor`: se leen como datos, nunca como código (`TypedData` de Java).

use crate::json::{self, Value};
use crate::problem::{ParamKind, Signature, SignatureError};

/// Por qué un valor no es del tipo que pide la firma. Los textos son los de `TypedData.validateValue`.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum ValueError {
    #[error(transparent)]
    Json(#[from] json::Error),
    /// Se esperaba una lista.
    #[error("{0}")]
    NotAList(ParamKind),
    #[error("Expected / esperado: {0}")]
    Kind(ParamKind),
    #[error("Orphan node / nodo sin padre")]
    Orphan,
}

/// Por qué no vale una entrada escrita a mano. Los textos son los de `TypedData.arguments`.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum InputError {
    #[error("Complete signature / complete la firma")]
    NoSignature,
    #[error(transparent)]
    Signature(#[from] SignatureError),
    #[error("parameter = value / parámetro = valor")]
    Form,
    /// No es de la firma, o está dos veces.
    #[error("Parameter / parámetro: {0}")]
    Parameter(String),
    #[error("{name}: {problem}")]
    Argument { name: String, problem: ValueError },
    #[error("Missing / falta: {0}")]
    Missing(String),
    /// El resultado esperado.
    #[error(transparent)]
    Expected(#[from] ValueError),
}

/// `String.trim` de Java: recorta todo lo que no supere el espacio.
pub(crate) fn java_trim(text: &str) -> &str {
    text.trim_matches(|c| c <= ' ')
}

/// Separa por las comas que no están dentro de un texto ni de una lista.
fn parts(text: &str) -> Vec<&str> {
    let mut result = Vec::new();
    let (mut start, mut depth) = (0, 0i32);
    let (mut quoted, mut escaped) = (false, false);
    for (i, c) in text.char_indices() {
        if escaped {
            escaped = false;
            continue;
        }
        if quoted && c == '\\' {
            escaped = true;
            continue;
        }
        if c == '"' {
            quoted = !quoted;
        }
        if quoted {
            continue;
        }
        match c {
            '[' => depth += 1,
            ']' => depth -= 1,
            ',' if depth == 0 => {
                result.push(java_trim(&text[start..i]));
                start = i + 1;
            }
            _ => {}
        }
    }
    if !java_trim(text).is_empty() {
        result.push(java_trim(&text[start..]));
    }
    result
}

/// Los valores en el orden de la firma.
///
/// # Errors
/// Si la firma no vale, si una parte no es `nombre = valor`, si nombra un parámetro que no existe o repetido, si un
/// valor no es de su tipo o si falta alguno.
pub fn arguments(signature: &Signature, input: &str) -> Result<Vec<Value>, InputError> {
    signature.validate()?;
    let mut slots: Vec<(&String, ParamKind, Option<Value>)> = signature
        .names
        .iter()
        .zip(&signature.types)
        .map(|(name, kind)| (name, *kind, None))
        .collect();
    for part in parts(input) {
        let (name, text) = part
            .split_once('=')
            .filter(|(name, _)| !name.is_empty())
            .ok_or(InputError::Form)?;
        let name = java_trim(name);
        let (_, kind, slot) = slots
            .iter_mut()
            .find(|(wanted, _, value)| *wanted == name && value.is_none())
            .ok_or_else(|| InputError::Parameter(name.to_owned()))?;
        let value = json::parse(text)
            .map_err(ValueError::from)
            .and_then(|value| validate_value(&value, *kind).map(|()| value))
            .map_err(|problem| InputError::Argument {
                name: name.to_owned(),
                problem,
            })?;
        *slot = Some(value);
    }
    slots
        .into_iter()
        .map(|(name, _, value)| value.ok_or_else(|| InputError::Missing(name.clone())))
        .collect()
}

/// Pares «nombre = valor» sin validar, para rellenar el campo de cada parámetro.
pub fn fields_of(input: &str) -> Vec<(String, String)> {
    let mut fields: Vec<(String, String)> = Vec::new();
    for part in parts(input) {
        let Some((name, value)) = part.split_once('=').filter(|(name, _)| !name.is_empty()) else {
            continue;
        };
        let (name, value) = (java_trim(name), java_trim(value).to_owned());
        match fields.iter_mut().find(|(n, _)| n == name) {
            Some(field) => field.1 = value,
            None => fields.push((name.to_owned(), value)),
        }
    }
    fields
}

/// La entrada a partir de los campos; los vacíos se omiten.
pub fn input_of(fields: &[(String, String)]) -> String {
    fields
        .iter()
        .filter(|(_, value)| !java_trim(value).is_empty())
        .map(|(name, value)| format!("{name} = {}", java_trim(value)))
        .collect::<Vec<_>>()
        .join(", ")
}

/// Comprueba la entrada y, si hay, el resultado esperado.
///
/// # Errors
/// Los de [`arguments`], y [`InputError::Expected`] si lo esperado no es del tipo que se compara.
pub fn validate(
    signature: &Signature,
    input: &str,
    expected: Option<&str>,
) -> Result<(), InputError> {
    arguments(signature, input)?;
    if let Some(expected) = expected {
        let value = json::parse(expected).map_err(ValueError::from)?;
        validate_value(&value, result_type(signature)?)?;
    }
    Ok(())
}

/// El tipo de lo que se compara: el argumento observado o, si no hay, el retorno.
///
/// # Errors
/// [`SignatureError::NothingToCompare`] si el método no devuelve nada y no se observa ningún argumento.
pub fn result_type(signature: &Signature) -> Result<ParamKind, SignatureError> {
    usize::try_from(signature.observed_argument)
        .ok()
        .and_then(|i| signature.types.get(i).copied())
        .or(signature.returns)
        .ok_or(SignatureError::NothingToCompare)
}

/// Comprueba que el valor es de ese tipo.
///
/// # Errors
/// Si el valor, o alguno de sus elementos, no es de ese tipo, o si un árbol tiene un nodo sin padre.
pub fn validate_value(value: &Value, kind: ParamKind) -> Result<(), ValueError> {
    let single = |valid: bool| valid.then_some(()).ok_or(ValueError::Kind(kind));
    let items = || value.as_array().ok_or(ValueError::NotAList(kind));
    let each = |element| {
        let mut items = items()?.iter();
        items.try_for_each(|item| validate_value(item, element))
    };
    match kind {
        ParamKind::Int => single(match value {
            Value::Int(i) => i32::try_from(*i).is_ok(),
            Value::Float(f) => *f == f64::from(*f as i32),
            _ => false,
        }),
        ParamKind::Boolean => single(matches!(value, Value::Bool(_))),
        ParamKind::String => single(matches!(value, Value::String(_))),
        ParamKind::IntArray | ParamKind::ListNode => each(ParamKind::Int),
        ParamKind::BooleanArray => each(ParamKind::Boolean),
        ParamKind::StringArray => each(ParamKind::String),
        ParamKind::TreeNode => {
            let nodes = items()?;
            let mut present = nodes.iter().filter(|node| **node != Value::Null);
            present.try_for_each(|node| validate_value(node, ParamKind::Int))?;
            check_tree(nodes)
        }
    }
}

/// Recorrido por niveles: cada nodo presente abre dos huecos; un valor sin hueco es un huérfano.
fn check_tree(items: &[Value]) -> Result<(), ValueError> {
    let mut available = 1usize;
    for item in items {
        if available == 0 {
            if *item != Value::Null {
                return Err(ValueError::Orphan);
            }
        } else {
            available -= 1;
            if *item != Value::Null {
                available += 2;
            }
        }
    }
    Ok(())
}

/// Compara como Java: por el JSON de cada valor, sin los nulos finales de un árbol.
///
/// # Errors
/// Si alguno de los dos no es de ese tipo.
pub fn equal(actual: &Value, expected: &Value, kind: ParamKind) -> Result<bool, ValueError> {
    validate_value(actual, kind)?;
    validate_value(expected, kind)?;
    let written = |value: &Value| match value.as_array() {
        Some(items) if kind == ParamKind::TreeNode => {
            let end = items
                .iter()
                .rposition(|item| *item != Value::Null)
                .map_or(0, |i| i + 1);
            json::write_array(&items[..end])
        }
        _ => json::write(value),
    };
    Ok(written(actual) == written(expected))
}
