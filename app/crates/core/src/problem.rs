//! Firma de un problema y sus casos de prueba, tal como se guardan.

use std::collections::HashSet;
use std::fmt;

use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::i18n::{Arg, Texts};
use crate::json::{Object, Value};
use crate::language::Language;

/// Tipo de un parámetro o del resultado. El nombre es el de la ficha y el del archivo guardado.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ParamKind {
    #[serde(rename = "int")]
    Int,
    #[serde(rename = "boolean")]
    Boolean,
    String,
    #[serde(rename = "int[]")]
    IntArray,
    #[serde(rename = "boolean[]")]
    BooleanArray,
    #[serde(rename = "String[]")]
    StringArray,
    ListNode,
    TreeNode,
}

/// Lo que devuelve un método que no devuelve nada. No es un [`ParamKind`]: ningún parámetro puede serlo.
const VOID: &str = "void";

impl ParamKind {
    pub const ALL: [Self; 8] = [
        Self::Int,
        Self::Boolean,
        Self::String,
        Self::IntArray,
        Self::BooleanArray,
        Self::StringArray,
        Self::ListNode,
        Self::TreeNode,
    ];

    pub fn name(self) -> &'static str {
        match self {
            Self::Int => "int",
            Self::Boolean => "boolean",
            Self::String => "String",
            Self::IntArray => "int[]",
            Self::BooleanArray => "boolean[]",
            Self::StringArray => "String[]",
            Self::ListNode => "ListNode",
            Self::TreeNode => "TreeNode",
        }
    }

    pub fn from_name(name: &str) -> Option<Self> {
        Self::ALL.into_iter().find(|kind| kind.name() == name)
    }

    /// Solo los arreglos y los nodos pueden cambiar durante la llamada.
    fn is_mutable(self) -> bool {
        !matches!(self, Self::Int | Self::Boolean | Self::String)
    }
}

impl fmt::Display for ParamKind {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.name())
    }
}

/// Por qué no vale una firma.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum SignatureError {
    /// No hay un tipo por cada nombre.
    Parameters,
    /// El nombre no es un identificador o está repetido.
    Name(String),
    /// Un tipo de parámetro que no se conoce.
    Type(String),
    /// El retorno no es un tipo conocido, o el argumento observado no existe.
    Return,
    /// `void` sin argumento observado.
    NothingToCompare,
    /// El argumento observado no puede cambiar durante la llamada.
    Immutable(String),
    /// Una línea de la ficha sin `:`. El texto lo pone quien la lee.
    Line(String),
    /// `observe` con un nombre que no es de la firma. El texto es ese nombre, como en Java.
    Observed(String),
}

impl SignatureError {
    /// Lo que se enseña.
    pub fn message(&self, texts: Texts) -> String {
        match self {
            Self::Parameters => texts.get("signature.parameters").to_owned(),
            Self::Name(name) => texts.format("signature.name", &[Arg::Text(name)]),
            Self::Type(kind) => texts.format("signature.type", &[Arg::Text(kind)]),
            Self::Return => texts.get("signature.return").to_owned(),
            Self::NothingToCompare => texts.get("signature.nothingToCompare").to_owned(),
            Self::Immutable(name) => texts.format("signature.immutable", &[Arg::Text(name)]),
            Self::Line(text) | Self::Observed(text) => text.clone(),
        }
    }
}

/// En español, como el registro.
impl fmt::Display for SignatureError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message(Texts::new("es")))
    }
}

/// Por qué no se puede leer un dato guardado. En un campo, el texto es su clave, como en Java.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
pub enum DataError {
    #[error("no es un objeto")]
    NotAnObject,
    /// Falta, o no es del tipo esperado.
    #[error("{0}")]
    Field(&'static str),
    #[error("{}", Texts::new("es").get("leet.fileLanguage"))]
    Language,
    #[error(transparent)]
    Signature(#[from] SignatureError),
}

impl DataError {
    /// Lo que se enseña.
    pub fn message(&self, texts: Texts) -> String {
        match self {
            Self::Language => texts.get("leet.fileLanguage").to_owned(),
            Self::Signature(error) => error.message(texts),
            Self::NotAnObject | Self::Field(_) => self.to_string(),
        }
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct Signature {
    pub names: Vec<String>,
    pub types: Vec<ParamKind>,
    /// `None`: `void`.
    pub returns: Option<ParamKind>,
    /// Argumento que se compara tras la llamada, o -1 para comparar el retorno.
    pub observed_argument: i32,
}

impl Signature {
    /// Comprueba que se puede llamar al método y que hay algo que comparar.
    ///
    /// # Errors
    /// La primera regla que no se cumple: un tipo por nombre, nombres válidos y sin repetir, y algo que comparar.
    pub fn validate(&self) -> Result<(), SignatureError> {
        check_parameters(&self.names, self.types.iter().copied().map(Ok))?;
        // Como en Java, un argumento observado que no existe se anuncia como un problema del retorno.
        let observed = match usize::try_from(self.observed_argument) {
            Ok(i) => Some(self.names.iter().zip(&self.types).nth(i)),
            Err(_) if self.observed_argument == -1 => None,
            Err(_) => return Err(SignatureError::Return),
        };
        match observed {
            Some(None) => Err(SignatureError::Return),
            Some(Some((name, kind))) if !kind.is_mutable() => {
                Err(SignatureError::Immutable(name.clone()))
            }
            None if self.returns.is_none() => Err(SignatureError::NothingToCompare),
            _ => Ok(()),
        }
    }

    /// Una firma leída de un texto, si vale.
    fn read(
        names: Vec<String>,
        types: &[String],
        returns: &str,
        observed_argument: i32,
    ) -> Result<Self, SignatureError> {
        let kinds = types.iter().map(|kind| {
            ParamKind::from_name(kind).ok_or_else(|| SignatureError::Type(kind.clone()))
        });
        let types = check_parameters(&names, kinds)?;
        let returns = match returns {
            VOID => None,
            kind => Some(ParamKind::from_name(kind).ok_or(SignatureError::Return)?),
        };
        let signature = Self {
            names,
            types,
            returns,
            observed_argument,
        };
        signature.validate()?;
        Ok(signature)
    }

    /// La firma como se escribe en la ficha: `nombre: tipo`, `-> retorno` y `observe nombre`, como
    /// `ProblemPanel.parseSignature`. Un texto vacío no tiene firma. `malformed` es el aviso de una línea sin `:`.
    ///
    /// # Errors
    /// Si una línea no tiene esa forma, si `observe` nombra algo que no es un parámetro o si la firma no vale.
    pub fn parse(text: &str, malformed: &str) -> Result<Option<Self>, SignatureError> {
        if text.trim().is_empty() {
            return Ok(None);
        }
        let (mut names, mut types) = (Vec::new(), Vec::new());
        let mut returns = "";
        let mut observed = None;
        for line in text.lines().map(str::trim).filter(|line| !line.is_empty()) {
            if let Some(kind) = line.strip_prefix("->") {
                returns = kind.trim();
            } else if let Some(name) = line.strip_prefix("observe ") {
                observed = Some(name.trim());
            } else {
                let (name, kind) = line
                    .split_once(':')
                    .ok_or_else(|| SignatureError::Line(malformed.to_owned()))?;
                names.push(name.trim().to_owned());
                types.push(kind.trim().to_owned());
            }
        }
        let observed = match observed {
            Some(observed) => names
                .iter()
                .position(|name| name == observed)
                .and_then(|i| i32::try_from(i).ok())
                .ok_or_else(|| SignatureError::Observed(observed.to_owned()))?,
            None => -1,
        };
        Self::read(names, &types, returns, observed).map(Some)
    }

    /// La firma como se guarda.
    ///
    /// # Errors
    /// Si falta un campo o no es de su tipo, o si la firma no vale.
    pub fn from_json(value: &Value) -> Result<Self, DataError> {
        let map = value.as_object().ok_or(DataError::Field("signature"))?;
        let names = strings(map, "names")?;
        let types = strings(map, "types")?;
        let returns = required(map, "returns")?;
        let observed = map
            .get("observedArgument")
            .and_then(Value::int_value)
            .ok_or(DataError::Field("observedArgument"))?;
        Ok(Self::read(names, &types, &returns, observed)?)
    }

    pub fn to_json(&self) -> Value {
        let names: Vec<Value> = self.names.iter().map(Value::from).collect();
        let types: Vec<Value> = self.types.iter().map(|t| Value::from(t.name())).collect();
        let mut map = Object::new();
        map.insert("names", names);
        map.insert("types", types);
        map.insert("returns", self.returns.map_or(VOID, ParamKind::name));
        map.insert("observedArgument", self.observed_argument);
        map.into()
    }
}

/// Los tipos, si cada parámetro vale. El nombre y el tipo de cada uno se miran juntos, como en Java: de eso depende
/// qué error se enseña cuando hay varios.
fn check_parameters(
    names: &[String],
    types: impl ExactSizeIterator<Item = Result<ParamKind, SignatureError>>,
) -> Result<Vec<ParamKind>, SignatureError> {
    if names.len() != types.len() {
        return Err(SignatureError::Parameters);
    }
    let mut seen = HashSet::new();
    let check = |(name, kind): (&String, _)| {
        if is_identifier(name) && seen.insert(name.clone()) {
            kind
        } else {
            Err(SignatureError::Name(name.clone()))
        }
    };
    names.iter().zip(types).map(check).collect()
}

fn is_identifier(name: &str) -> bool {
    let mut chars = name.chars();
    chars
        .next()
        .is_some_and(|c| c.is_ascii_alphabetic() || c == '_')
        && chars.all(|c| c.is_ascii_alphanumeric() || c == '_')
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
    pub language: Language,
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
            language: Language::Java,
            provenance: String::new(),
        }
    }

    /// El caso como se guarda. Sin `id`, se le da uno nuevo.
    ///
    /// # Errors
    /// Si falta un campo obligatorio, si alguno no es de su tipo o si el lenguaje no es `JAVA` ni `KOTLIN`.
    pub fn from_json(value: &Value) -> Result<Self, DataError> {
        let map = value.as_object().ok_or(DataError::Field("case"))?;
        let flag = |key: &str| map.get(key) == Some(&Value::Bool(true));
        Ok(Self {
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
            provenance: optional(map, "provenance", "")?,
            language: language(map)?,
        })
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
        map.insert("language", self.language.name());
        map.insert("provenance", &self.provenance);
        map.into()
    }
}

/// El lenguaje de un caso, una ficha o una sesión; Java si no lo dice.
pub(crate) fn language(map: &Object) -> Result<Language, DataError> {
    Language::from_name(&optional(map, "language", "JAVA")?).ok_or(DataError::Language)
}

/// Texto obligatorio.
pub(crate) fn required(map: &Object, key: &'static str) -> Result<String, DataError> {
    map.get(key)
        .and_then(Value::as_str)
        .map(str::to_owned)
        .ok_or(DataError::Field(key))
}

/// Texto opcional: ausente o `null` usa `fallback`; otro tipo es un error.
pub(crate) fn optional(
    map: &Object,
    key: &'static str,
    fallback: &str,
) -> Result<String, DataError> {
    match map.get(key) {
        Some(_) => required(map, key),
        None => Ok(fallback.to_owned()),
    }
}

fn strings(map: &Object, key: &'static str) -> Result<Vec<String>, DataError> {
    let list = map
        .get(key)
        .and_then(Value::as_array)
        .ok_or(DataError::Field(key))?;
    list.iter()
        .map(|v| v.as_str().map(str::to_owned).ok_or(DataError::Field(key)))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cada_tipo_se_guarda_con_su_nombre() {
        for kind in ParamKind::ALL {
            assert_eq!(serde_json::to_value(kind).unwrap(), kind.name());
            assert_eq!(ParamKind::from_name(kind.name()), Some(kind));
        }
    }

    #[test]
    fn un_parametro_no_puede_ser_void() {
        assert_eq!(ParamKind::from_name(VOID), None);
    }

    /// `ProblemSignature.validate` mira el nombre y el tipo de cada parámetro antes de pasar al siguiente.
    #[test]
    fn de_varios_errores_se_ensena_el_primero_como_en_java() {
        let error = |text: &str| Signature::parse(text, "").unwrap_err().to_string();
        assert_eq!(
            error("1a: long\n-> int"),
            "Nombre de parámetro no válido o repetido: 1a"
        );
        assert_eq!(error("a: long\n1b: int\n-> int"), "Tipo no admitido: long");
        assert_eq!(
            error("a: int\n-> long\nobserve a"),
            "Falta el tipo de retorno o no se admite."
        );
    }

    #[test]
    fn un_argumento_observado_menor_que_menos_uno_es_un_error_del_retorno() {
        let mut signature = Signature::parse("a: int\n-> int", "").unwrap().unwrap();
        signature.observed_argument = -2;
        assert_eq!(signature.validate(), Err(SignatureError::Return));
    }

    #[test]
    fn observar_algo_que_no_es_un_parametro_nombra_lo_que_se_escribio() {
        let error = Signature::parse("a: int[]\n-> void\nobserve b", "").unwrap_err();
        assert_eq!(error, SignatureError::Observed("b".into()));
    }
}
