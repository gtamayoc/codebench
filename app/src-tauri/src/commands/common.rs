//! Lo que comparten los comandos de Leet y los del juez.
//!
//! Los comandos dicen qué falla con un [`Problem`]: la clave de un texto de `app/i18n` y su argumento.

use codebench_core::engine::{Engine, Environment, Language};
use codebench_core::history::{self, History};
use codebench_core::json;
use codebench_core::process::Cancel;
use codebench_core::project::Problem;
use codebench_core::session::Session;
use codebench_core::tools::{self, Jdk, Kotlinc, SystemEnv};
use tauri::{AppHandle, Manager};

use crate::state::{App, lock};

pub(super) const MAIN_CLASS: &str = "Solution";

pub(super) fn problem(key: &'static str, arg: impl ToString) -> Problem {
    Problem {
        key,
        arg: arg.to_string(),
    }
}

/// Un aviso que ya es texto legible.
pub(super) fn message(text: impl ToString) -> Problem {
    problem("error.message", text)
}

/// La sesión que manda la interfaz. Viaja con el mismo JSON con el que se guarda.
///
/// # Errors
/// `error.message` con el campo que falta o no vale.
pub(super) fn session_of(text: &str) -> Result<Session, Problem> {
    let value = json::parse(text).map_err(message)?;
    Session::from_json(&value).map_err(message)
}

pub(super) fn jdks(app: &App) -> Vec<Jdk> {
    let extra = lock(&app.settings).extra_jdk_folders.clone();
    tools::find_jdks(&SystemEnv::current(), &extra)
}

/// Las herramientas de una sesión: su JDK o el primero, y `kotlinc` si es Kotlin.
pub(super) struct Tools {
    language: Language,
    jdk: Option<Jdk>,
    kotlinc: Option<Kotlinc>,
    kotlin_compiler: Option<Jdk>,
}

impl Tools {
    pub(super) fn of(app: &App, session: &Session) -> Self {
        Self::in_language(app, session, session.language)
    }

    /// La referencia puede estar escrita en otro lenguaje que la solución.
    pub(super) fn in_language(app: &App, session: &Session, language: Language) -> Self {
        let found = jdks(app);
        let (jdk, _) = tools::pick_jdk(&found, session.jdk_home.as_deref());
        let kotlinc = (language == Language::Kotlin)
            .then(|| tools::find_kotlinc(&SystemEnv::current()))
            .flatten();
        Self {
            language,
            jdk: jdk.cloned(),
            kotlinc,
            kotlin_compiler: tools::kotlin_compiler(&found).cloned(),
        }
    }

    pub(super) fn environment(&self) -> Environment<'_> {
        Environment {
            language: self.language,
            jdk: self.jdk.as_ref(),
            kotlinc: self.kotlinc.as_ref(),
            kotlin_compiler: self.kotlin_compiler.as_ref(),
        }
    }
}

pub(super) fn engine(app: &App) -> Engine {
    Engine::new(
        app.data.workspace().join("runs"),
        app.texts,
        app.log.clone(),
    )
}

pub(super) fn record(app: &App, execution: &history::Execution) {
    if let Some(history) = app
        .history
        .get_or_init(|| History::open(&app.data.workspace(), app.log.clone()))
    {
        history.record(execution);
    }
}

/// Registra la ejecución en curso, deteniendo la anterior, y hace el trabajo fuera del hilo de la interfaz.
pub(super) async fn work<T: Send + 'static>(
    handle: AppHandle,
    app: &App,
    job: impl FnOnce(&App, &Cancel) -> T + Send + 'static,
) -> Result<T, Problem> {
    let cancel = Cancel::default();
    let previous = lock(&app.run).replace(cancel.clone());
    if let Some(previous) = previous {
        previous.cancel();
    }
    tauri::async_runtime::spawn_blocking(move || job(&handle.state::<App>(), &cancel))
        .await
        .map_err(|error| problem("status.internalError", error))
}
