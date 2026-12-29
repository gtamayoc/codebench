//! Entradas tipadas `nombre = valor`: se leen como datos, nunca como código (`TypedData` de Java).

use std::fmt;

use crate::i18n::{Arg, Texts};
use crate::json::{self, Value};
use crate::problem::{ParamKind, Signature, SignatureError};

/// Por qué un valor no es del tipo que pide la firma.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum ValueError {
    Json(#[from] json::Error),
    /// Se esperaba una lista.
    NotAList(ParamKind),
    Kind(ParamKind),
    /// Un nodo de un árbol sin padre.
    Orphan,
}

impl ValueError {
    /// Lo que se enseña.
    pub fn message(&self, texts: Texts) -> String {
        match self {
            Self::Json(error) => error.message(texts),
            Self::NotAList(kind) => texts.format("typed.notAList", &[Arg::Text(kind.name())]),
            Self::Kind(kind) => texts.format("typed.kind", &[Arg::Text(kind.name())]),
            Self::Orphan => texts.get("typed.orphan").to_owned(),
        }
    }
}

/// En español, como el registro.
impl fmt::Display for ValueError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message(Texts::new("es")))
    }
}

/// Por qué no vale una entrada escrita a mano.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum InputError {
    NoSignature,
    Signature(#[from] SignatureError),
    /// Una parte que no es `nombre = valor`.
    Form,
    /// No es de la firma, o está dos veces.
    Parameter(String),
    Argument {
        name: String,
        problem: ValueError,
    },
    Missing(String),
    /// El resultado esperado.
    Expected(#[from] ValueError),
}

impl InputError {
    /// Lo que se enseña.
    pub fn message(&self, texts: Texts) -> String {
        match self {
            Self::NoSignature => texts.get("typed.noSignature").to_owned(),
            Self::Signature(error) => error.message(texts),
            Self::Form => texts.get("typed.form").to_owned(),
            Self::Parameter(name) => texts.format("typed.parameter", &[Arg::Text(name)]),
            Self::Argument { name, problem } => format!("{name}: {}", problem.message(texts)),
            Self::Missing(name) => texts.format("typed.missing", &[Arg::Text(name)]),
            Self::Expected(problem) => problem.message(texts),
        }
    }
}

/// En español, como el registro.
impl fmt::Display for InputError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message(Texts::new("es")))
    }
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cada_error_se_explica_solo_en_el_idioma_de_la_interfaz() {
        let list = ValueError::NotAList(ParamKind::IntArray);
        let argument = InputError::Argument {
            name: "nums".into(),
            problem: ValueError::Kind(ParamKind::Int),
        };
        for (error, spanish, english) in [
            (
                InputError::NoSignature,
                "Completa la firma del problema.",
                "Complete the problem signature.",
            ),
            (
                InputError::Signature(SignatureError::Type("long".into())),
                "Tipo no admitido: long",
                "Unsupported type: long",
            ),
            (
                InputError::Form,
                "Escribe cada dato como «parámetro = valor».",
                "Write each input as \"parameter = value\".",
            ),
            (
                InputError::Parameter("otro".into()),
                "Parámetro desconocido o repetido: otro",
                "Unknown or repeated parameter: otro",
            ),
            (argument, "nums: Se esperaba int", "nums: Expected int"),
            (
                InputError::Missing("nums".into()),
                "Falta el parámetro: nums",
                "Missing parameter: nums",
            ),
            (
                InputError::Expected(list),
                "Se esperaba una lista: int[]",
                "Expected a list: int[]",
            ),
            (
                InputError::Expected(ValueError::Orphan),
                "El árbol tiene un nodo sin padre.",
                "The tree has a node without a parent.",
            ),
            (
                InputError::Expected(json::parse("[1").unwrap_err().into()),
                "JSON no válido en la posición 2: fin inesperado",
                "Invalid JSON at position 2: unexpected end",
            ),
        ] {
            assert_eq!(error.message(Texts::new("es")), spanish);
            assert_eq!(error.message(Texts::new("en")), english);
        }
    }
}
