//! Estado compartido por los comandos.

use std::collections::HashMap;
use std::io;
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
    /// Turno para escribir los ajustes. Ver [`App::save_settings`].
    saving: Mutex<()>,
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
            saving: Mutex::default(),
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

    /// Guarda los ajustes en vigor sin tenerlos bloqueados mientras se escribe: el disco tarda decenas de milisegundos y
    /// otros comandos los leen.
    ///
    /// La copia se hace ya con el turno: así, de dos guardados simultáneos, el que escribe después lleva lo más nuevo.
    ///
    /// # Errors
    /// Los de [`Settings::save`].
    pub fn save_settings(&self) -> io::Result<()> {
        let _turn = lock(&self.saving);
        let settings = lock(&self.settings).clone();
        settings.save(&self.data.workspace(), &self.log)
    }
}

/// Un comando que falló a medias no debe dejar inservibles a los demás.
pub fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}
