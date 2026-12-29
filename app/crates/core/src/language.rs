//! Los lenguajes en los que se puede escribir una solución.

use serde::{Deserialize, Serialize};

/// Se guarda como `JAVA` o `KOTLIN`. Al leerlo dan igual las mayúsculas; cualquier otro nombre es un error.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(into = "&'static str", try_from = "String")]
pub enum Language {
    Java,
    Kotlin,
}

#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error)]
#[error("lenguaje desconocido: {0}")]
pub struct UnknownLanguage(String);

impl Language {
    /// `None` si no se reconoce.
    pub fn from_name(name: &str) -> Option<Self> {
        [Self::Java, Self::Kotlin]
            .into_iter()
            .find(|language| name.eq_ignore_ascii_case(language.name()))
    }

    /// El nombre con el que se guarda.
    pub fn name(self) -> &'static str {
        match self {
            Self::Java => "JAVA",
            Self::Kotlin => "KOTLIN",
        }
    }

    pub fn extension(self) -> &'static str {
        match self {
            Self::Java => ".java",
            Self::Kotlin => ".kt",
        }
    }
}

impl From<Language> for &'static str {
    fn from(language: Language) -> Self {
        language.name()
    }
}

impl TryFrom<String> for Language {
    type Error = UnknownLanguage;

    fn try_from(name: String) -> Result<Self, UnknownLanguage> {
        Self::from_name(&name).ok_or(UnknownLanguage(name))
    }
}

#[cfg(test)]
mod tests {
    use super::Language;

    #[test]
    fn se_guarda_en_mayusculas_y_se_lee_de_cualquier_forma() {
        for (language, name) in [(Language::Java, "JAVA"), (Language::Kotlin, "KOTLIN")] {
            let saved = format!("\"{name}\"");
            assert_eq!(serde_json::to_string(&language).unwrap(), saved);
            for text in [saved.to_lowercase(), saved] {
                assert_eq!(serde_json::from_str::<Language>(&text).unwrap(), language);
            }
        }
    }

    #[test]
    fn un_lenguaje_desconocido_es_un_error_y_no_java() {
        for name in ["", "PYTHON", "JAVA ", "KT"] {
            assert_eq!(Language::from_name(name), None);
            let error = serde_json::from_str::<Language>(&format!("\"{name}\"")).unwrap_err();
            assert!(
                error
                    .to_string()
                    .starts_with(&format!("lenguaje desconocido: {name}"))
            );
        }
    }
}
