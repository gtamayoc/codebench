//! Textos traducidos. Los generales salen de la app Java (`i18n/es.json` y `en.json`, que regenera
//! `tools/GoldenDump.java`); los propios de esta versión están en `extra.*.json`.

use std::collections::HashMap;
use std::sync::OnceLock;

use crate::json;

const ES: [&str; 2] = [
    include_str!("../../../i18n/es.json"),
    include_str!("../../../i18n/extra.es.json"),
];
const EN: [&str; 2] = [
    include_str!("../../../i18n/en.json"),
    include_str!("../../../i18n/extra.en.json"),
];

/// Argumento de un texto con huecos `{0}`, `{1}`…
#[derive(Clone, Copy, Debug)]
pub enum Arg<'a> {
    /// Los enteros se agrupan con comas, como `MessageFormat` con `Locale.ROOT`.
    Int(i64),
    Text(&'a str),
}

#[derive(Clone, Copy, Debug)]
pub struct Texts {
    entries: &'static HashMap<String, String>,
}

impl Texts {
    /// Cualquier idioma distinto de `en` es español.
    pub fn new(language: &str) -> Self {
        static SPANISH: OnceLock<HashMap<String, String>> = OnceLock::new();
        static ENGLISH: OnceLock<HashMap<String, String>> = OnceLock::new();
        let entries = if language.eq_ignore_ascii_case("en") {
            ENGLISH.get_or_init(|| load(EN))
        } else {
            SPANISH.get_or_init(|| load(ES))
        };
        Self { entries }
    }

    pub fn all(&self) -> &'static HashMap<String, String> {
        self.entries
    }

    /// Una clave desconocida se muestra tal cual.
    pub fn get<'a>(&self, key: &'a str) -> &'a str {
        self.entries.get(key).map_or(key, String::as_str)
    }

    pub fn format(&self, key: &str, args: &[Arg]) -> String {
        let mut rest = self.get(key);
        let mut out = String::new();
        // Una sola pasada: un argumento que contenga "{0}" no se vuelve a sustituir.
        while let Some(start) = rest.find('{') {
            let (before, after) = rest.split_at(start);
            out.push_str(before);
            let hole = after[1..]
                .split_once('}')
                .and_then(|(index, tail)| Some((args.get(index.parse::<usize>().ok()?)?, tail)));
            match hole {
                Some((arg, tail)) => {
                    match arg {
                        Arg::Int(value) => out.push_str(&grouped(*value)),
                        Arg::Text(text) => out.push_str(text),
                    }
                    rest = tail;
                }
                None => {
                    out.push('{');
                    rest = &after[1..];
                }
            }
        }
        out + rest
    }
}

fn load(files: [&str; 2]) -> HashMap<String, String> {
    let mut entries = HashMap::new();
    for file in files {
        // Las pruebas garantizan que los archivos embebidos son objetos JSON de textos.
        if let Ok(json::Value::Object(map)) = json::parse(file) {
            for (key, value) in map.iter() {
                if let Some(text) = value.as_str() {
                    entries.insert(key.to_owned(), text.to_owned());
                }
            }
        }
    }
    entries
}

fn grouped(value: i64) -> String {
    let digits = value.unsigned_abs().to_string();
    let mut out = String::from(if value < 0 { "-" } else { "" });
    for (i, digit) in digits.chars().enumerate() {
        if i > 0 && (digits.len() - i).is_multiple_of(3) {
            out.push(',');
        }
        out.push(digit);
    }
    out
}
