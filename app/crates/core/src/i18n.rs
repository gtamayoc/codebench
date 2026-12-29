//! Textos traducidos. Los generales vienen de la app Java (`i18n/es.json` y `en.json`) y los añadidos después están en
//! `extra.*.json`. Todos se editan a mano, en los dos idiomas.

use std::collections::HashMap;
use std::sync::OnceLock;

use crate::json;

/// Nombre y contenido de cada archivo de textos.
type File = (&'static str, &'static str);

const ES: [File; 2] = [
    ("es.json", include_str!("../../../i18n/es.json")),
    ("extra.es.json", include_str!("../../../i18n/extra.es.json")),
];
const EN: [File; 2] = [
    ("en.json", include_str!("../../../i18n/en.json")),
    ("extra.en.json", include_str!("../../../i18n/extra.en.json")),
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
    loaded: &'static Loaded,
}

#[derive(Debug, Default)]
struct Loaded {
    entries: HashMap<String, String>,
    errors: Vec<String>,
}

impl Texts {
    /// Cualquier idioma distinto de `en` es español.
    pub fn new(language: &str) -> Self {
        static SPANISH: OnceLock<Loaded> = OnceLock::new();
        static ENGLISH: OnceLock<Loaded> = OnceLock::new();
        let loaded = if language.eq_ignore_ascii_case("en") {
            ENGLISH.get_or_init(|| load(EN))
        } else {
            SPANISH.get_or_init(|| load(ES))
        };
        Self { loaded }
    }

    pub fn all(&self) -> &'static HashMap<String, String> {
        &self.loaded.entries
    }

    /// Lo que no se pudo leer de los archivos de textos: sus claves se muestran tal cual. Quien abre la aplicación
    /// lo registra.
    pub fn errors(&self) -> &'static [String] {
        &self.loaded.errors
    }

    /// Una clave desconocida se muestra tal cual.
    pub fn get<'a>(&self, key: &'a str) -> &'a str {
        self.loaded.entries.get(key).map_or(key, String::as_str)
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

fn load(files: [File; 2]) -> Loaded {
    let mut loaded = Loaded::default();
    for (name, content) in files {
        let map = match json::parse(content) {
            Ok(json::Value::Object(map)) => map,
            Ok(_) => {
                loaded.errors.push(format!("{name}: no es un objeto"));
                continue;
            }
            Err(error) => {
                loaded.errors.push(format!("{name}: {error}"));
                continue;
            }
        };
        for (key, value) in map.iter() {
            match value.as_str() {
                Some(text) => {
                    loaded.entries.insert(key.to_owned(), text.to_owned());
                }
                None => loaded.errors.push(format!("{name}: {key} no es un texto")),
            }
        }
    }
    loaded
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

#[cfg(test)]
mod tests {
    use std::collections::BTreeSet;

    use super::*;

    #[test]
    fn los_textos_de_la_app_se_leen_enteros() {
        for language in ["es", "en"] {
            assert_eq!(Texts::new(language).errors(), [] as [String; 0]);
        }
    }

    #[test]
    fn los_dos_idiomas_tienen_las_mismas_claves_con_los_textos_propios() {
        let keys = |language| -> BTreeSet<&String> { Texts::new(language).all().keys().collect() };
        assert_eq!(keys("es"), keys("en"));
    }

    #[test]
    fn un_archivo_roto_se_informa_y_los_demas_textos_se_usan() {
        let loaded = load([("bien.json", r#"{"a": "A"}"#), ("mal.json", r#"{"b": "#)]);
        assert_eq!(loaded.entries.get("a").map(String::as_str), Some("A"));
        assert_eq!(
            loaded.errors,
            ["mal.json: JSON no válido en la posición 6: fin inesperado"]
        );
    }

    #[test]
    fn un_valor_que_no_es_texto_se_informa() {
        let loaded = load([("uno.json", r#"{"a": 1}"#), ("dos.json", "[]")]);
        assert_eq!(
            loaded.errors,
            ["uno.json: a no es un texto", "dos.json: no es un objeto"]
        );
    }
}
