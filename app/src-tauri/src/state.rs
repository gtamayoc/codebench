//! Estado compartido por los comandos.

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Mutex, MutexGuard, OnceLock};

use codebench_core::config::Settings;
use codebench_core::data_dir::DataDir;
use codebench_core::history::History;
use codebench_core::i18n::Texts;
use codebench_core::judge::Judge;
use codebench_core::log::Log;
use codebench_core::onli_state::OnliCodeState;
use codebench_core::process::Cancel;

pub struct App {
    pub data: DataDir,
    pub log: Log,
    /// Fijos desde el arranque: el idioma cambia al reiniciar.
    pub texts: Texts,
    pub language: String,
    pub settings: Mutex<Settings>,
    pub onli: Mutex<OnliCodeState>,
    /// Proyecto abierto en OnliCode.
    pub project: Mutex<Option<PathBuf>>,
    /// Ejecución en curso.
    pub run: Mutex<Option<Cancel>>,
    /// Un juez recién creado que comprueba pocas respuestas, a la espera de que el usuario decida.
    pub unsaved_judge: Mutex<Option<(String, Judge)>>,
    /// Casos juez que llegaron con una ficha todavía sin guardar, por sesión.
    pub arrived_judges: Mutex<HashMap<String, Judge>>,
    /// Lo que respondió cada referencia a cada entrada.
    pub answers: Mutex<HashMap<u64, String>>,
    /// Se abre la primera vez que hace falta; `None` si no se puede.
    pub history: OnceLock<Option<History>>,
}

impl App {
    pub fn open(data: DataDir) -> Self {
        let log = data.log();
        let workspace = data.workspace();
        let settings = Settings::load(&workspace, &log);
        let onli = OnliCodeState::load(&workspace, log.clone());
        let texts = Texts::new(&settings.language);
        for error in texts.errors() {
            log.error("Textos no válidos: se muestran sus claves", error);
        }
        Self {
            texts,
            language: settings.language.clone(),
            settings: Mutex::new(settings),
            onli: Mutex::new(onli),
            project: Mutex::default(),
            run: Mutex::default(),
            unsaved_judge: Mutex::default(),
            arrived_judges: Mutex::default(),
            answers: Mutex::default(),
            history: OnceLock::new(),
            data,
            log,
        }
    }
}

/// Un comando que falló a medias no debe dejar inservibles a los demás.
pub fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}
