//! Sesión de Leet: un problema con su código, casos y versiones guardadas (`sessions/<id>.json`).

use std::time::{SystemTime, UNIX_EPOCH};

use uuid::Uuid;

use crate::i18n::Texts;
use crate::json::{Object, Value};
use crate::language::Language;
use crate::problem::{self, DataError, Signature, TestCase, optional, required};

/// Los ejemplos de `Session.java`: `Run` ejecuta `main` y los casos llaman al método.
const SAMPLE_JAVA: &str = "// Solución de ejemplo. La clase debe llamarse Solution.\n// Run ejecuta main; Run All llama al método de la tabla de casos.\nimport java.util.*;\npublic class Solution {\n    public boolean canMakeArithmeticProgression(int[] arr) {\n        Arrays.sort(arr);\n        for (int i = 2; i < arr.length; i++) {\n            if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false;\n        }\n        return true;\n    }\n\n    public static void main(String[] args) {\n        System.out.println(new Solution().canMakeArithmeticProgression(new int[]{3, 5, 7, 9}));\n        System.err.println(\"Aviso de prueba por stderr\");\n    }\n}\n";
const SAMPLE_KOTLIN: &str = "// Solución de ejemplo en Kotlin. La clase debe llamarse Solution.\nclass Solution {\n    fun canMakeArithmeticProgression(arr: IntArray): Boolean {\n        arr.sort()\n        for (i in 2 until arr.size) {\n            if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false\n        }\n        return true\n    }\n}\n\nfun main(args: Array<String>) {\n    println(Solution().canMakeArithmeticProgression(intArrayOf(3, 5, 7, 9)))\n    System.err.println(\"Aviso de prueba por stderr\")\n}\n";

pub fn sample_code(language: Language) -> &'static str {
    match language {
        Language::Java => SAMPLE_JAVA,
        Language::Kotlin => SAMPLE_KOTLIN,
    }
}

/// Casos del ejemplo; la entrada usa la sintaxis del lenguaje.
pub fn default_cases(language: Language, texts: Texts) -> Vec<TestCase> {
    let (open, close) = match language {
        Language::Java => ("new int[]{", "}"),
        Language::Kotlin => ("intArrayOf(", ")"),
    };
    [
        ("case.progression", "3, 5, 7, 9", "true"),
        ("case.none", "1, 2, 4, 8", "false"),
        ("case.equal", "5, 5, 5, 5", "true"),
        ("case.descending", "20, 15, 10, 5", "true"),
    ]
    .map(|(name, values, expected)| {
        TestCase::new(texts.get(name), &format!("{open}{values}{close}"), expected)
    })
    .into()
}

/// Foto del código en un momento dado.
#[derive(Clone, Debug, PartialEq)]
pub struct Version {
    pub name: String,
    pub saved_at: i64,
    pub code: String,
}

#[derive(Clone, Debug, PartialEq)]
pub struct Session {
    pub id: String,
    pub name: String,
    pub method: String,
    pub code: String,
    /// Milisegundos desde la época Unix, igual que `updated_at` y `Version::saved_at`.
    pub created_at: i64,
    pub updated_at: i64,
    pub language: Language,
    /// `None`: el JDK predeterminado.
    pub jdk_home: Option<String>,
    pub statement: String,
    pub constraints: String,
    pub origin: String,
    pub signature: Option<Signature>,
    pub notes: String,
    pub cases: Vec<TestCase>,
    pub versions: Vec<Version>,
}

/// Milisegundos desde la época Unix (`System.currentTimeMillis`).
pub fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |since| since.as_millis() as i64)
}

impl Session {
    /// Sesión sin código ni casos, todavía sin guardar.
    pub fn blank(name: &str) -> Self {
        let now = now_ms();
        Self {
            id: Uuid::new_v4().to_string(),
            name: name.to_owned(),
            method: String::new(),
            code: String::new(),
            created_at: now,
            updated_at: now,
            language: Language::Java,
            jdk_home: None,
            statement: String::new(),
            constraints: String::new(),
            origin: String::new(),
            signature: None,
            notes: String::new(),
            cases: Vec::new(),
            versions: Vec::new(),
        }
    }

    /// El problema de ejemplo, con su código y sus casos.
    pub fn sample(name: &str, texts: Texts) -> Self {
        Self {
            method: "canMakeArithmeticProgression".into(),
            code: SAMPLE_JAVA.into(),
            cases: default_cases(Language::Java, texts),
            ..Self::blank(name)
        }
    }

    /// La sesión como se guarda. Los campos que no existían en versiones anteriores pueden faltar.
    ///
    /// # Errors
    /// Si falta un campo obligatorio, si alguno no es de su tipo o si el lenguaje, la firma o un caso no valen.
    pub fn from_json(value: &Value) -> Result<Self, DataError> {
        let map = value.as_object().ok_or(DataError::NotAnObject)?;
        let list = |key: &'static str| {
            map.get(key)
                .and_then(Value::as_array)
                .ok_or(DataError::Field(key))
        };
        Ok(Self {
            id: required(map, "id")?,
            name: optional(map, "name", "")?,
            method: optional(map, "method", "")?,
            code: optional(map, "code", "")?,
            created_at: number(map, "createdAt")?,
            updated_at: number(map, "updatedAt")?,
            language: problem::language(map)?,
            jdk_home: match map.get("jdkHome") {
                Some(_) => Some(required(map, "jdkHome")?),
                None => None,
            },
            statement: optional(map, "statement", "")?,
            constraints: optional(map, "constraints", "")?,
            origin: optional(map, "origin", "")?,
            signature: map.get("signature").map(Signature::from_json).transpose()?,
            notes: optional(map, "notes", "")?,
            cases: list("cases")?
                .iter()
                .map(TestCase::from_json)
                .collect::<Result<_, _>>()?,
            versions: list("versions")?
                .iter()
                .map(Version::from_json)
                .collect::<Result<_, _>>()?,
        })
    }

    /// Los campos y su orden son los de `SessionStore.toMap`.
    pub fn to_json(&self) -> Value {
        let mut map = Object::new();
        map.insert("id", &self.id);
        map.insert("name", &self.name);
        map.insert("method", &self.method);
        map.insert("code", &self.code);
        map.insert("createdAt", self.created_at);
        map.insert("updatedAt", self.updated_at);
        map.insert("language", self.language.name());
        map.insert("jdkHome", self.jdk_home.as_ref());
        map.insert("statement", &self.statement);
        map.insert("constraints", &self.constraints);
        map.insert("origin", &self.origin);
        if let Some(signature) = &self.signature {
            map.insert("signature", signature.to_json());
        }
        map.insert("notes", &self.notes);
        map.insert(
            "cases",
            self.cases.iter().map(TestCase::to_json).collect::<Vec<_>>(),
        );
        map.insert(
            "versions",
            self.versions
                .iter()
                .map(Version::to_json)
                .collect::<Vec<_>>(),
        );
        map.into()
    }
}

impl Version {
    fn from_json(value: &Value) -> Result<Self, DataError> {
        let map = value.as_object().ok_or(DataError::Field("versions"))?;
        Ok(Self {
            name: optional(map, "name", "")?,
            saved_at: number(map, "savedAt")?,
            code: optional(map, "code", "")?,
        })
    }

    fn to_json(&self) -> Value {
        let mut map = Object::new();
        map.insert("name", &self.name);
        map.insert("savedAt", self.saved_at);
        map.insert("code", &self.code);
        map.into()
    }
}

fn number(map: &Object, key: &'static str) -> Result<i64, DataError> {
    map.get(key)
        .and_then(Value::long_value)
        .ok_or(DataError::Field(key))
}
