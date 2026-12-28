//! Entradas tipadas `nombre = valor`: se leen como datos, nunca como código (`TypedData` de Java).

use crate::json::{self, Value};
use crate::problem::Signature;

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

/// Los valores en el orden de la firma. Los mensajes de error son los de Java.
pub fn arguments(signature: &Signature, input: &str) -> Result<Vec<Value>, String> {
    signature.validate()?;
    let mut values: Vec<Option<Value>> = vec![None; signature.names.len()];
    for part in parts(input) {
        let Some((name, text)) = part.split_once('=').filter(|(name, _)| !name.is_empty()) else {
            return Err("parameter = value / parámetro = valor".into());
        };
        let name = java_trim(name);
        let index = signature.names.iter().position(|n| n == name);
        let Some(index) = index.filter(|&i| values[i].is_none()) else {
            return Err(format!("Parameter / parámetro: {name}"));
        };
        let value = json::parse(text)
            .map_err(|e| e.to_string())
            .and_then(|value| validate_value(&value, &signature.types[index]).map(|()| value))
            .map_err(|e| format!("{name}: {e}"))?;
        values[index] = Some(value);
    }
    values
        .into_iter()
        .zip(&signature.names)
        .map(|(value, name)| value.ok_or_else(|| format!("Missing / falta: {name}")))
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
pub fn validate(signature: &Signature, input: &str, expected: Option<&str>) -> Result<(), String> {
    arguments(signature, input)?;
    if let Some(expected) = expected {
        let value = json::parse(expected).map_err(|e| e.to_string())?;
        validate_value(&value, result_type(signature))?;
    }
    Ok(())
}

/// El tipo de lo que se compara: el retorno o el argumento observado.
pub fn result_type(signature: &Signature) -> &str {
    usize::try_from(signature.observed_argument)
        .ok()
        .and_then(|i| signature.types.get(i))
        .unwrap_or(&signature.returns)
}

pub fn validate_value(value: &Value, kind: &str) -> Result<(), String> {
    if kind.ends_with("[]") || kind == "ListNode" || kind == "TreeNode" {
        let items = value.as_array().ok_or(kind)?;
        let element = kind.strip_suffix("[]").unwrap_or("int");
        for item in items {
            if kind == "TreeNode" && *item == Value::Null {
                continue;
            }
            validate_value(item, element)?;
        }
        if kind == "TreeNode" {
            check_tree(items)?;
        }
        return Ok(());
    }
    let valid = match (kind, value) {
        ("String", Value::String(_)) | ("boolean", Value::Bool(_)) => true,
        ("int", Value::Int(i)) => i32::try_from(*i).is_ok(),
        ("int", Value::Float(f)) => *f == f64::from(*f as i32),
        _ => false,
    };
    if valid {
        Ok(())
    } else {
        Err(format!("Expected / esperado: {kind}"))
    }
}

/// Recorrido por niveles: cada nodo presente abre dos huecos; un valor sin hueco es un huérfano.
fn check_tree(items: &[Value]) -> Result<(), String> {
    let mut available = 1usize;
    for item in items {
        if available == 0 {
            if *item != Value::Null {
                return Err("Orphan node / nodo sin padre".into());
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
pub fn equal(actual: &Value, expected: &Value, kind: &str) -> Result<bool, String> {
    validate_value(actual, kind)?;
    validate_value(expected, kind)?;
    let written = |value: &Value| match value.as_array() {
        Some(items) if kind == "TreeNode" => {
            let end = items
                .iter()
                .rposition(|item| *item != Value::Null)
                .map_or(0, |i| i + 1);
            json::write(&Value::Array(items[..end].to_vec()))
        }
        _ => json::write(value),
    };
    Ok(written(actual) == written(expected))
}
