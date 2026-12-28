//! JSON con el mismo formato y las mismas tolerancias que `codebench.storage.Json` de la app Java.
//!
//! No se usa `serde_json`: los archivos deben salir byte a byte como los escribe Java, y los datos que teclea el
//! usuario deben aceptarse o rechazarse con los mismos mensajes (las posiciones cuentan unidades UTF-16).

use std::collections::HashMap;
use std::fmt::Write as _;

/// Java desborda la pila con un anidamiento enorme; aquí se rechaza.
const MAX_DEPTH: usize = 512;
/// Claves a partir de las que un objeto se lee con índice: recorrerlas en cada inserción es cuadrático.
const INDEXED_FROM: usize = 32;

#[derive(Clone, Debug, PartialEq)]
pub enum Value {
    Null,
    Bool(bool),
    Int(i64),
    Float(f64),
    String(String),
    Array(Vec<Value>),
    Object(Object),
}

/// Objeto con las claves en orden de inserción, como el `LinkedHashMap` de Java.
#[derive(Clone, Debug, Default, PartialEq)]
pub struct Object(Vec<(String, Value)>);

impl Object {
    pub fn new() -> Self {
        Self::default()
    }

    /// Una clave repetida cambia el valor y conserva su posición.
    pub fn insert(&mut self, key: impl Into<String>, value: impl Into<Value>) {
        let (key, value) = (key.into(), value.into());
        match self.0.iter_mut().find(|(k, _)| *k == key) {
            Some(entry) => entry.1 = value,
            None => self.0.push((key, value)),
        }
    }

    /// Valor de la clave; `null` cuenta como ausente, igual que `map.get(key) == null` en Java.
    pub fn get(&self, key: &str) -> Option<&Value> {
        self.raw(key).filter(|v| **v != Value::Null)
    }

    /// Valor de la clave tal como está, `null` incluido (`map.containsKey` de Java).
    pub fn raw(&self, key: &str) -> Option<&Value> {
        self.0.iter().find(|(k, _)| k == key).map(|(_, v)| v)
    }

    pub fn iter(&self) -> impl Iterator<Item = (&str, &Value)> {
        self.0.iter().map(|(k, v)| (k.as_str(), v))
    }
}

impl Value {
    pub fn as_str(&self) -> Option<&str> {
        match self {
            Value::String(s) => Some(s),
            _ => None,
        }
    }

    pub fn as_object(&self) -> Option<&Object> {
        match self {
            Value::Object(o) => Some(o),
            _ => None,
        }
    }

    pub fn as_array(&self) -> Option<&[Value]> {
        match self {
            Value::Array(a) => Some(a),
            _ => None,
        }
    }

    /// `Number.longValue()` de Java.
    pub fn long_value(&self) -> Option<i64> {
        match *self {
            Value::Int(i) => Some(i),
            Value::Float(f) => Some(f as i64),
            _ => None,
        }
    }

    /// `Number.intValue()` de Java: un entero grande se recorta, un decimal grande se satura.
    pub fn int_value(&self) -> Option<i32> {
        match *self {
            Value::Int(i) => Some(i as i32),
            Value::Float(f) => Some(f as i32),
            _ => None,
        }
    }
}

macro_rules! value_from {
    ($($source:ty => $variant:ident),*) => {$(
        impl From<$source> for Value {
            fn from(value: $source) -> Self {
                Value::$variant(value.into())
            }
        }
    )*};
}
value_from!(bool => Bool, i64 => Int, i32 => Int, &str => String, String => String, &String => String,
    Vec<Value> => Array, Object => Object);

impl<T: Into<Value>> From<Option<T>> for Value {
    fn from(value: Option<T>) -> Self {
        value.map_or(Value::Null, Into::into)
    }
}

/// Por qué un texto no es JSON válido. Los mensajes son los de la app Java.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error)]
pub enum Error {
    /// `position` cuenta unidades UTF-16 desde el principio del texto.
    #[error("JSON no válido en la posición {position}: {problem}")]
    Syntax { position: usize, problem: Syntax },
    /// Un número mal escrito, o un entero que no cabe en un `long`.
    #[error("For input string: \"{0}\"")]
    Number(String),
}

/// Lo que falla en la posición de un [`Error::Syntax`].
#[derive(Debug, Clone, Copy, PartialEq, Eq, thiserror::Error)]
pub enum Syntax {
    #[error("fin inesperado")]
    UnexpectedEnd,
    #[error("texto sobrante")]
    TrailingText,
    #[error("demasiado anidado")]
    TooDeep,
    #[error("se esperaba '{0}'")]
    ExpectedChar(char),
    #[error("se esperaba {0}")]
    ExpectedWord(&'static str),
    #[error("se esperaba ',' o '{0}'")]
    ExpectedCommaOr(char),
    #[error("valor no válido")]
    InvalidValue,
    #[error("escape no válido")]
    InvalidEscape,
    #[error("escape unicode incompleto")]
    IncompleteUnicodeEscape,
}

/// Lee un único valor JSON, con espacios alrededor si los hay.
///
/// # Errors
///
/// [`Error::Syntax`] si el texto no sigue la gramática que acepta la app Java o anida más de 512 niveles, y
/// [`Error::Number`] si un número no se puede representar.
pub fn parse(text: &str) -> Result<Value, Error> {
    let units: Vec<u16> = text.encode_utf16().collect();
    let mut parser = Parser {
        text: &units,
        pos: 0,
        depth: 0,
    };
    parser.skip_whitespace();
    let value = parser.value()?;
    parser.skip_whitespace();
    if parser.pos != units.len() {
        return Err(parser.error(Syntax::TrailingText));
    }
    Ok(value)
}

/// `Character.isWhitespace` de Java (no incluye los espacios de no separación).
pub(crate) fn is_java_whitespace(unit: u16) -> bool {
    matches!(
        unit,
        0x09..=0x0D | 0x1C..=0x20 | 0x1680 | 0x2000..=0x2006 | 0x2008..=0x200A | 0x2028 | 0x2029 | 0x205F | 0x3000
    )
}

struct Parser<'a> {
    text: &'a [u16],
    pos: usize,
    depth: usize,
}

impl Parser<'_> {
    fn error(&self, problem: Syntax) -> Error {
        Error::Syntax {
            position: self.pos,
            problem,
        }
    }

    fn peek(&self) -> Option<u16> {
        self.text.get(self.pos).copied()
    }

    fn peek_is(&self, expected: u8) -> bool {
        self.peek() == Some(expected.into())
    }

    fn next(&mut self) -> Result<u16, Error> {
        let unit = self
            .peek()
            .ok_or_else(|| self.error(Syntax::UnexpectedEnd))?;
        self.pos += 1;
        Ok(unit)
    }

    fn skip_whitespace(&mut self) {
        while self.peek().is_some_and(is_java_whitespace) {
            self.pos += 1;
        }
    }

    fn expect_char(&mut self, expected: char) -> Result<(), Error> {
        if u32::from(self.next()?) != u32::from(expected) {
            return Err(self.error(Syntax::ExpectedChar(expected)));
        }
        Ok(())
    }

    fn word(&mut self, word: &'static str, value: Value) -> Result<Value, Error> {
        let matches = word
            .bytes()
            .enumerate()
            .all(|(i, b)| self.text.get(self.pos + i) == Some(&u16::from(b)));
        if !matches {
            return Err(self.error(Syntax::ExpectedWord(word)));
        }
        self.pos += word.len();
        Ok(value)
    }

    fn value(&mut self) -> Result<Value, Error> {
        let Some(unit) = self.peek() else {
            return Err(self.error(Syntax::UnexpectedEnd));
        };
        match char::from_u32(unit.into()) {
            Some('{') => self.nested(Self::object),
            Some('[') => self.nested(Self::array),
            Some('"') => self.string().map(Value::String),
            Some('t') => self.word("true", Value::Bool(true)),
            Some('f') => self.word("false", Value::Bool(false)),
            Some('n') => self.word("null", Value::Null),
            _ => self.number(),
        }
    }

    fn nested(&mut self, read: fn(&mut Self) -> Result<Value, Error>) -> Result<Value, Error> {
        self.depth += 1;
        if self.depth > MAX_DEPTH {
            return Err(self.error(Syntax::TooDeep));
        }
        let value = read(self);
        self.depth -= 1;
        value
    }

    fn object(&mut self) -> Result<Value, Error> {
        let mut object = Object::new();
        let mut positions = HashMap::new();
        self.pos += 1;
        self.skip_whitespace();
        if self.peek_is(b'}') {
            self.pos += 1;
            return Ok(Value::Object(object));
        }
        loop {
            self.skip_whitespace();
            let key = self.string()?;
            self.skip_whitespace();
            self.expect_char(':')?;
            self.skip_whitespace();
            let value = self.value()?;
            insert_indexed(&mut object, &mut positions, key, value);
            self.skip_whitespace();
            match char::from_u32(self.next()?.into()) {
                Some('}') => return Ok(Value::Object(object)),
                Some(',') => {}
                _ => return Err(self.error(Syntax::ExpectedCommaOr('}'))),
            }
        }
    }

    fn array(&mut self) -> Result<Value, Error> {
        let mut list = Vec::new();
        self.pos += 1;
        self.skip_whitespace();
        if self.peek_is(b']') {
            self.pos += 1;
            return Ok(Value::Array(list));
        }
        loop {
            self.skip_whitespace();
            list.push(self.value()?);
            self.skip_whitespace();
            match char::from_u32(self.next()?.into()) {
                Some(']') => return Ok(Value::Array(list)),
                Some(',') => {}
                _ => return Err(self.error(Syntax::ExpectedCommaOr(']'))),
            }
        }
    }

    fn string(&mut self) -> Result<String, Error> {
        self.expect_char('"')?;
        let mut units = Vec::new();
        loop {
            let unit = self.next()?;
            if unit == u16::from(b'"') {
                // Un sustituto suelto no existe en UTF-8: Java lo guarda como '?'.
                return Ok(char::decode_utf16(units)
                    .map(|c| c.unwrap_or('?'))
                    .collect());
            }
            if unit != u16::from(b'\\') {
                units.push(unit);
                continue;
            }
            let escape = self.next()?;
            units.push(match char::from_u32(escape.into()) {
                Some(c @ ('"' | '\\' | '/')) => c as u16,
                Some('b') => 0x08,
                Some('f') => 0x0C,
                Some('n') => 0x0A,
                Some('r') => 0x0D,
                Some('t') => 0x09,
                Some('u') => self.unicode_escape()?,
                _ => return Err(self.error(Syntax::InvalidEscape)),
            });
        }
    }

    fn unicode_escape(&mut self) -> Result<u16, Error> {
        let Some(digits) = self.text.get(self.pos..self.pos + 4) else {
            return Err(self.error(Syntax::IncompleteUnicodeEscape));
        };
        let mut unit = 0;
        for &digit in digits {
            let value = char::from_u32(digit.into())
                .and_then(|c| c.to_digit(16))
                .ok_or_else(|| self.error(Syntax::InvalidEscape))?;
            unit = unit * 16 + value;
        }
        self.pos += 4;
        Ok(unit as u16)
    }

    fn number(&mut self) -> Result<Value, Error> {
        let mut token = String::new();
        while let Some(c) = self.peek().and_then(|u| u8::try_from(u).ok()) {
            if !b"-0123456789.eE".contains(&c) {
                break;
            }
            token.push(c.into());
            self.pos += 1;
        }
        if token.is_empty() {
            return Err(self.error(Syntax::InvalidValue));
        }
        let value = if token.contains(['.', 'e', 'E']) {
            token.parse().ok().map(Value::Float)
        } else {
            token.parse().ok().map(Value::Int)
        };
        value.ok_or(Error::Number(token))
    }
}

/// [`Object::insert`] con un índice de posiciones, que solo se llena si el objeto llega a ser grande.
fn insert_indexed(
    object: &mut Object,
    positions: &mut HashMap<String, usize>,
    key: String,
    value: Value,
) {
    if object.0.len() < INDEXED_FROM {
        object.insert(key, value);
        return;
    }
    if positions.is_empty() {
        let keys = object.0.iter().map(|(key, _)| key.clone());
        positions.extend(keys.zip(0..));
    }
    match positions.get(&key) {
        Some(&position) => object.0[position].1 = value,
        None => {
            positions.insert(key.clone(), object.0.len());
            object.0.push((key, value));
        }
    }
}

/// Texto JSON con sangría de dos espacios y salto de línea final.
pub fn write(value: &Value) -> String {
    let mut out = String::new();
    write_value(&mut out, value, 0);
    out.push('\n');
    out
}

/// Lo mismo que [`write()`] con un `Value::Array`, sin tener que construirlo.
pub fn write_array(items: &[Value]) -> String {
    let mut out = String::new();
    write_items(&mut out, items, 0);
    out.push('\n');
    out
}

/// En una sola línea, sin espacios: datos para otro programa o para mostrarlos.
pub fn write_line(value: &Value) -> String {
    let mut out = String::new();
    compact(&mut out, value);
    out
}

fn compact(out: &mut String, value: &Value) {
    match value {
        Value::Array(list) => {
            out.push('[');
            for (i, item) in list.iter().enumerate() {
                if i > 0 {
                    out.push(',');
                }
                compact(out, item);
            }
            out.push(']');
        }
        Value::Object(object) => {
            out.push('{');
            for (i, (key, item)) in object.iter().enumerate() {
                if i > 0 {
                    out.push(',');
                }
                write_string(out, key);
                out.push(':');
                compact(out, item);
            }
            out.push('}');
        }
        other => write_value(out, other, 0),
    }
}

fn write_value(out: &mut String, value: &Value, indent: usize) {
    match value {
        Value::Null => out.push_str("null"),
        Value::Bool(b) => out.push_str(if *b { "true" } else { "false" }),
        Value::Int(i) => out.push_str(&i.to_string()),
        Value::Float(f) => out.push_str(&java_double(*f)),
        Value::String(s) => write_string(out, s),
        Value::Array(list) => write_items(out, list, indent),
        Value::Object(object) => write_block(out, ['{', '}'], indent, &object.0, |out, entry| {
            write_string(out, &entry.0);
            out.push_str(": ");
            write_value(out, &entry.1, indent + 1);
        }),
    }
}

fn write_items(out: &mut String, items: &[Value], indent: usize) {
    write_block(out, ['[', ']'], indent, items, |out, item| {
        write_value(out, item, indent + 1);
    });
}

fn write_block<T>(
    out: &mut String,
    [open, close]: [char; 2],
    indent: usize,
    items: &[T],
    mut write_item: impl FnMut(&mut String, &T),
) {
    out.push(open);
    if !items.is_empty() {
        for (i, item) in items.iter().enumerate() {
            out.push_str(if i == 0 { "\n" } else { ",\n" });
            pad(out, indent + 1);
            write_item(out, item);
        }
        out.push('\n');
        pad(out, indent);
    }
    out.push(close);
}

fn pad(out: &mut String, indent: usize) {
    for _ in 0..indent {
        out.push_str("  ");
    }
}

fn write_string(out: &mut String, text: &str) {
    out.push('"');
    for c in text.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if c < ' ' => {
                // Escribir en un String no falla.
                let _ = write!(out, "\\u{:04x}", u32::from(c));
            }
            c => out.push(c),
        }
    }
    out.push('"');
}

/// `Double.toString` de Java.
fn java_double(value: f64) -> String {
    if value.is_nan() {
        return "NaN".into();
    }
    if value.is_infinite() {
        return if value > 0.0 { "Infinity" } else { "-Infinity" }.into();
    }
    let magnitude = value.abs();
    if value == 0.0 || (1e-3..1e7).contains(&magnitude) {
        let plain = value.to_string();
        return if plain.contains('.') {
            plain
        } else {
            plain + ".0"
        };
    }
    let scientific = format!("{value:e}");
    let (mantissa, exponent) = scientific.split_once('e').unwrap_or((&scientific, "0"));
    let fraction = if mantissa.contains('.') { "" } else { ".0" };
    format!("{mantissa}{fraction}E{exponent}")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn message(text: &str) -> String {
        parse(text).unwrap_err().to_string()
    }

    #[test]
    fn cada_error_tiene_el_mensaje_de_java() {
        let at = |position, problem: &str| {
            format!("JSON no válido en la posición {position}: {problem}")
        };
        for (text, expected) in [
            ("", at(0, "fin inesperado")),
            ("1 2", at(2, "texto sobrante")),
            ("{\"a\" 1}", at(6, "se esperaba ':'")),
            ("nulo", at(0, "se esperaba null")),
            ("[1 2]", at(4, "se esperaba ',' o ']'")),
            ("{\"a\": 1 2}", at(9, "se esperaba ',' o '}'")),
            ("?", at(0, "valor no válido")),
            ("\"\\x\"", at(3, "escape no válido")),
            ("\"\\u12", at(3, "escape unicode incompleto")),
            ("1-2", "For input string: \"1-2\"".to_owned()),
        ] {
            assert_eq!(message(text), expected, "{text}");
        }
    }

    #[test]
    fn un_objeto_grande_conserva_el_orden_y_el_ultimo_valor_de_cada_clave() {
        let entries: Vec<String> = (0..100)
            .chain([5, 40, 99])
            .enumerate()
            .map(|(value, key)| format!("\"k{key}\": {value}"))
            .collect();
        let parsed = parse(&format!("{{{}}}", entries.join(","))).unwrap();
        let mut expected = Object::new();
        for key in 0..100 {
            expected.insert(format!("k{key}"), key);
        }
        for (key, value) in [("k5", 100), ("k40", 101), ("k99", 102)] {
            expected.insert(key, value);
        }
        assert_eq!(parsed, Value::Object(expected));
    }

    #[test]
    fn write_array_escribe_lo_mismo_que_write() {
        for text in ["[]", "[1, null, [2.5, []], {\"a\": [\"ñ\"]}]"] {
            let value = parse(text).unwrap();
            assert_eq!(write_array(value.as_array().unwrap()), write(&value));
        }
    }
}
