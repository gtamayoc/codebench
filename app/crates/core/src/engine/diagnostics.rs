//! Errores del archivo del usuario dentro de la salida del compilador (`CompileDiagnostics` de Java).

use serde::Serialize;

use crate::typed::java_trim;

#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct Diagnostic {
    /// Empieza en 1.
    pub line: u32,
    /// Varios errores de una línea van separados por saltos de línea.
    pub message: String,
}

/// Solo errores (no advertencias) y solo de `file_name`; en el orden en que aparecen.
pub fn errors_for(output: &str, file_name: &str) -> Vec<Diagnostic> {
    let mut errors: Vec<Diagnostic> = Vec::new();
    for raw in output.split('\n') {
        let Some((line, message)) = parse(java_trim(raw), file_name) else {
            continue;
        };
        let message = java_trim(message);
        match errors.iter_mut().find(|error| error.line == line) {
            Some(error) => {
                error.message.push('\n');
                error.message.push_str(message);
            }
            None => errors.push(Diagnostic {
                line,
                message: message.to_owned(),
            }),
        }
    }
    errors
}

fn parse<'a>(line: &'a str, file_name: &str) -> Option<(u32, &'a str)> {
    // En las expresiones de Java, `.` no casa con estos separadores: la línea entera se descarta.
    if line.contains(['\r', '\u{85}', '\u{2028}', '\u{2029}']) {
        return None;
    }
    // `javac` y `kotlinc` actual: "ruta/Solution.java:3:22: error: mensaje".
    if let Some((number, rest)) = location(line, file_name)
        && let Some(message) = rest.strip_prefix(": error: ")
    {
        return Some((number, message));
    }
    // `kotlinc` antiguo: "e: file:///ruta/Solution.kt:3:5 mensaje".
    let rest = line.strip_prefix("e: ")?;
    let (number, rest) = location(rest.strip_prefix("file:///").unwrap_or(rest), file_name)?;
    let message = rest.trim_start();
    (message.len() < rest.len()).then_some((number, message))
}

/// Busca `[ruta/]archivo:línea[:columna]` y devuelve la línea y lo que sigue.
fn location<'a>(text: &'a str, file_name: &str) -> Option<(u32, &'a str)> {
    let marker = format!("{file_name}:");
    text.rmatch_indices(&marker).find_map(|(start, _)| {
        if start > 0 && !text[..start].ends_with(['/', '\\']) {
            return None;
        }
        let (number, mut rest) = digits(&text[start + marker.len()..])?;
        if let Some((_, after)) = rest.strip_prefix(':').and_then(digits) {
            rest = after;
        }
        Some((number.parse().ok()?, rest))
    })
}

fn digits(text: &str) -> Option<(&str, &str)> {
    let end = text
        .find(|c: char| !c.is_ascii_digit())
        .unwrap_or(text.len());
    (end > 0).then(|| text.split_at(end))
}
