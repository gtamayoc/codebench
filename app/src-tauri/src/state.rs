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
    /// Turno para escribir los ajustes o el estado de OnliCode. Ver [`App::save_settings`].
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

    /// Guarda el estado de OnliCode igual que [`Self::save_settings`]. Si no se puede, queda registrado y en vigor hasta
    /// cerrar.
    pub fn save_onli(&self) {
        let _turn = lock(&self.saving);
        let onli = lock(&self.onli).clone();
        let _ = onli.save();
    }
}

/// Un comando que falló a medias no debe dejar inservibles a los demás.
pub fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
    mutex
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}

#[cfg(test)]
mod tests {
    use std::thread;
    use std::time::Duration;

    use super::*;

    /// Con la copia hecha antes de tener el turno, el que espera escribiría después un estado ya viejo.
    #[test]
    fn el_guardado_que_espera_su_turno_lleva_lo_mas_nuevo() {
        let root = std::env::temp_dir().join(format!("codebench-estado-{}", std::process::id()));
        let app = App::open(DataDir {
            root: root.clone(),
            is_fallback: false,
        });
        thread::scope(|scope| {
            let turn = lock(&app.saving);
            let waiting = scope.spawn(|| app.save_onli());
            // Tiempo de sobra para que llegue a esperar. Si no llega, la prueba pasa igual: no puede fallar sin motivo.
            thread::sleep(Duration::from_millis(200));
            assert!(!waiting.is_finished());
            lock(&app.onli).add_recent_project("demo", "C:\\demo");
            drop(turn);
        });
        let saved = OnliCodeState::load(&app.data.workspace(), app.log);
        std::fs::remove_dir_all(&root).expect("borrar la carpeta de la prueba");
        assert_eq!(saved.recent_projects().len(), 1);
    }
}
