//! Lo que puede impedir al motor hacer su trabajo.

use std::io;

use thiserror::Error;

use crate::i18n::{Arg, Texts};
use crate::problem::SignatureError;
use crate::typed::InputError;

/// Un fallo que no es del código que se prueba.
#[derive(Debug, Error)]
pub enum EngineError {
    /// El disco, o el proceso que no arranca.
    #[error(transparent)]
    Io(#[from] io::Error),
    /// El archivo de resultados no tiene lo que debía. La solución comparte carpeta con él y puede haberlo cambiado.
    #[error("resultado ilegible")]
    Unreadable,
    #[error("nombre de clase no válido: '{0}'")]
    ClassName(String),
    #[error(transparent)]
    Json(#[from] serde_json::Error),
    /// Una entrada que no encaja con la firma.
    #[error(transparent)]
    Input(#[from] InputError),
    /// Una firma sin nada que comparar.
    #[error(transparent)]
    Signature(#[from] SignatureError),
}

impl EngineError {
    /// Si la causa son los datos del problema y no la app: se enseña tal cual, sin llamarlo «error interno».
    pub(super) fn is_about_data(&self) -> bool {
        matches!(self, Self::Input(_) | Self::Signature(_))
    }

    /// Lo que se enseña.
    pub fn message(&self, texts: Texts) -> String {
        let cause = match self {
            Self::Input(error) => return error.message(texts),
            Self::Signature(error) => return error.message(texts),
            Self::Unreadable => texts.get("engine.unreadable").to_owned(),
            other => other.to_string(),
        };
        texts.format("error.internal", &[Arg::Text(&cause)])
    }
}

#[cfg(test)]
mod tests {
    use std::io;

    use super::EngineError;
    use crate::i18n::Texts;
    use crate::typed::InputError;

    #[test]
    fn solo_los_fallos_de_la_app_se_llaman_error_interno() {
        let texts = Texts::new("es");
        let denied = io::Error::from(io::ErrorKind::PermissionDenied);
        let text = denied.to_string();
        let error = EngineError::from(denied);
        assert_eq!(error.message(texts), format!("Error interno: {text}"));
        // La causa se conserva entera, no solo su texto.
        assert!(matches!(error, EngineError::Io(e) if e.kind() == io::ErrorKind::PermissionDenied));
        assert_eq!(
            EngineError::Unreadable.message(texts),
            "Error interno: Resultado ilegible"
        );
        for texts in [texts, Texts::new("en")] {
            let missing = EngineError::from(InputError::NoSignature);
            assert_eq!(
                missing.message(texts),
                InputError::NoSignature.message(texts)
            );
        }
    }
}
