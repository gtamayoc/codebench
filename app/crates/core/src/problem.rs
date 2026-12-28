//! Firma de un problema y sus casos de prueba, tal como se guardan.

use std::collections::HashSet;

use uuid::Uuid;

use crate::json::{Object, Value};

/// Tipos admitidos en parámetros y retorno (`void`, solo en el retorno).
pub const TYPES: [&str; 9] = [
    "int",
    "boolean",
    "String",
    "int[]",
    "boolean[]",
    "String[]",
    "ListNode",
    "TreeNode",
    "void",
];

#[derive(Clone, Debug, PartialEq)]
pub struct Signature {
    pub names: Vec<String>,
    pub types: Vec<String>,
    pub returns: String,
    /// Argumento que se compara tras la llamada, o -1 para comparar el retorno.
    pub observed_argument: i32,
}

impl Signature {
    /// Los mensajes son los de `ProblemSignature.validate`.
    pub fn validate(&self) -> Result<(), String> {
        if self.names.len() != self.types.len() {
            return Err("Parameters / parámetros".into());
        }
        let mut unique = HashSet::new();
        for (name, kind) in self.names.iter().zip(&self.types) {
            if !is_identifier(name) || !unique.insert(name) {
                return Err(format!("Parameter / parámetro: {name}"));
            }
            if !TYPES.contains(&kind.as_str()) || kind == "void" {
                return Err(format!("Type / tipo: {kind}"));
            }
        }
        let observed = usize::try_from(self.observed_argument).ok();
        if !TYPES.contains(&self.returns.as_str())
            || self.observed_argument < -1
            || observed.is_some_and(|i| i >= self.names.len())
        {
            return Err("Return / retorno".into());
        }
        match observed {
            None if self.returns == "void" => {
                Err("Select observed argument / seleccione argumento a comparar".into())
            }
            // Solo los arreglos y los nodos pueden cambiar durante la llamada.
            Some(i) if !is_mutable(&self.types[i]) => Err(format!(
                "Observed must be an array or node / observado debe ser arreglo o nodo: {}",
                self.names[i]
            )),
            _ => Ok(()),
        }
    }

    /// La firma como se escribe en la ficha: `nombre: tipo`, `-> retorno` y `observe nombre`, como
    /// `ProblemPanel.parseSignature`. Un texto vacío no tiene firma. `malformed` es el aviso de una línea sin `:`.
    pub fn parse(text: &str, malformed: &str) -> Result<Option<Self>, String> {
        if text.trim().is_empty() {
            return Ok(None);
        }
        let mut signature = Self {
            names: Vec::new(),
            types: Vec::new(),
            returns: String::new(),
            observed_argument: -1,
        };
        let mut observed = None;
        for line in text.lines().map(str::trim).filter(|line| !line.is_empty()) {
            if let Some(returns) = line.strip_prefix("->") {
                signature.returns = returns.trim().to_owned();
            } else if let Some(name) = line.strip_prefix("observe ") {
                observed = Some(name.trim().to_owned());
            } else {
                let (name, kind) = line.split_once(':').ok_or(malformed)?;
                signature.names.push(name.trim().to_owned());
                signature.types.push(kind.trim().to_owned());
            }
        }
        if let Some(observed) = observed {
            let at = signature.names.iter().position(|name| *name == observed);
            signature.observed_argument = at.and_then(|i| i32::try_from(i).ok()).ok_or(observed)?;
        }
        signature.validate()?;
        Ok(Some(signature))
    }

    pub fn from_json(value: &Value) -> Result<Self, String> {
        let map = value.as_object().ok_or("signature")?;
        let signature = Self {
            names: strings(map, "names")?,
            types: strings(map, "types")?,
            returns: required(map, "returns")?,
            observed_argument: map
                .get("observedArgument")
                .and_then(Value::int_value)
                .ok_or("observedArgument")?,
        };
        signature.validate()?;
        Ok(signature)
    }

    pub fn to_json(&self) -> Value {
        let list = |items: &[String]| items.iter().map(Value::from).collect::<Vec<_>>();
        let mut map = Object::new();
        map.insert("names", list(&self.names));
        map.insert("types", list(&self.types));
        map.insert("returns", &self.returns);
        map.insert("observedArgument", self.observed_argument);
        map.into()
    }
}

fn is_identifier(name: &str) -> bool {
    let mut chars = name.chars();
    chars
        .next()
        .is_some_and(|c| c.is_ascii_alphabetic() || c == '_')
        && chars.all(|c| c.is_ascii_alphanumeric() || c == '_')
}

fn is_mutable(kind: &str) -> bool {
    kind.ends_with("[]") || kind == "ListNode" || kind == "TreeNode"
}

/// Caso de prueba. La firma es la de la sesión, no se guarda en cada caso.
#[derive(Clone, Debug, PartialEq)]
pub struct TestCase {
    pub id: String,
    pub name: String,
    pub input: String,
    pub expected: String,
    pub example: bool,
    /// La entrada son datos tipados, no código.
    pub data: bool,
    pub has_expected: bool,
    /// `JAVA` o `KOTLIN`.
    pub language: String,
    pub provenance: String,
}

impl TestCase {
    pub fn new(name: &str, input: &str, expected: &str) -> Self {
        Self {
            id: Uuid::new_v4().to_string(),
            name: name.to_owned(),
            input: input.to_owned(),
            expected: expected.to_owned(),
            example: false,
            data: false,
            has_expected: true,
            language: "JAVA".into(),
            provenance: String::new(),
        }
    }

    pub fn from_json(value: &Value) -> Result<Self, String> {
        let map = value.as_object().ok_or("case")?;
        let flag = |key: &str| map.get(key) == Some(&Value::Bool(true));
        let case = Self {
            name: required(map, "name")?,
            input: required(map, "input")?,
            expected: required(map, "expected")?,
            id: match map.get("id") {
                Some(_) => required(map, "id")?,
                None => Uuid::new_v4().to_string(),
            },
            example: flag("example"),
            data: flag("data"),
            has_expected: map.get("hasExpected") != Some(&Value::Bool(false)),
            language: optional(map, "language", "JAVA")?,
            provenance: optional(map, "provenance", "")?,
        };
        if case.language != "JAVA" && case.language != "KOTLIN" {
            return Err("Language / lenguaje".into());
        }
        Ok(case)
    }

    pub fn to_json(&self) -> Value {
        let mut map = Object::new();
        map.insert("id", &self.id);
        map.insert("name", &self.name);
        map.insert("input", &self.input);
        map.insert("expected", &self.expected);
        map.insert("example", self.example);
        map.insert("data", self.data);
        map.insert("hasExpected", self.has_expected);
        map.insert("language", &self.language);
        map.insert("provenance", &self.provenance);
        map.into()
    }
}

/// Texto obligatorio. El error es el nombre de la clave, como en Java.
pub(crate) fn required(map: &Object, key: &str) -> Result<String, String> {
    map.get(key)
        .and_then(Value::as_str)
        .map(str::to_owned)
        .ok_or_else(|| key.to_owned())
}

/// Texto opcional: ausente o `null` usa `fallback`; otro tipo es un error.
pub(crate) fn optional(map: &Object, key: &str, fallback: &str) -> Result<String, String> {
    match map.get(key) {
        Some(_) => required(map, key),
        None => Ok(fallback.to_owned()),
    }
}

fn strings(map: &Object, key: &str) -> Result<Vec<String>, String> {
    let list = map.get(key).and_then(Value::as_array).ok_or(key)?;
    list.iter()
        .map(|v| v.as_str().map(str::to_owned).ok_or_else(|| key.to_owned()))
        .collect()
}
