//! Arranque, ventana y lo común a los dos modos.

use std::collections::HashMap;
use std::path::Path;

use codebench_core::config::Settings;
use codebench_core::project::Problem;
use serde::{Deserialize, Serialize};
use tauri::{LogicalSize, State, WebviewWindow};
use tauri_plugin_dialog::DialogExt;

use crate::state::{App, lock};

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SettingsDto {
    pub language: String,
    pub editor_font_size: i32,
    pub tab_size: i32,
    pub word_wrap: bool,
    pub extra_jdk_folders: Vec<String>,
}

impl From<&Settings> for SettingsDto {
    fn from(settings: &Settings) -> Self {
        Self {
            language: settings.language.clone(),
            editor_font_size: settings.editor_font_size,
            tab_size: settings.tab_size,
            word_wrap: settings.word_wrap,
            extra_jdk_folders: settings.extra_jdk_folders.clone(),
        }
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Boot {
    version: &'static str,
    language: String,
    texts: &'static HashMap<String, String>,
    settings: SettingsDto,
    last_mode: String,
    /// Dónde quedan los datos si la carpeta del `.exe` es de solo lectura.
    data_fallback: Option<String>,
}

#[tauri::command(async)]
pub fn boot(app: State<App>) -> Boot {
    Boot {
        version: env!("CARGO_PKG_VERSION"),
        language: app.language.clone(),
        texts: app.texts.all(),
        settings: SettingsDto::from(&*lock(&app.settings)),
        last_mode: lock(&app.onli).last_mode.clone(),
        data_fallback: app
            .data
            .is_fallback
            .then(|| app.data.root.display().to_string()),
    }
}

#[tauri::command(async)]
pub fn set_last_mode(app: State<App>, mode: &str) {
    let mut onli = lock(&app.onli);
    onli.set_last_mode(mode);
    if let Err(error) = onli.save() {
        app.log.error("No se pudo guardar el último modo", error);
    }
}

/// Los ajustes en vigor, por si algo los cambió fuera del diálogo.
#[tauri::command(async)]
pub fn current_settings(app: State<App>) -> SettingsDto {
    SettingsDto::from(&*lock(&app.settings))
}

#[tauri::command(async)]
pub fn save_settings(app: State<App>, settings: SettingsDto) -> Result<(), Problem> {
    let mut current = lock(&app.settings);
    current.language = settings.language;
    current.editor_font_size = settings.editor_font_size.clamp(8, 32);
    current.tab_size = settings.tab_size.clamp(2, 8);
    current.word_wrap = settings.word_wrap;
    current.extra_jdk_folders.clear();
    for folder in &settings.extra_jdk_folders {
        current.add_jdk_folder(Path::new(folder));
    }
    current
        .save(&app.data.workspace(), &app.log)
        .map_err(|_| Problem {
            key: "status.saveFailed",
            arg: String::new(),
        })
}

/// `None` si se cancela.
#[tauri::command]
pub async fn pick_folder(window: WebviewWindow, title: String) -> Option<String> {
    let picked = window
        .dialog()
        .file()
        .set_parent(&window)
        .set_title(title)
        .blocking_pick_folder()?;
    Some(picked.into_path().ok()?.to_string_lossy().into_owned())
}

/// Tamaño, mínimo y si admite redimensionar de cada pantalla.
fn layout_of(screen: &str) -> (f64, f64, Option<(f64, f64)>) {
    match screen {
        "onlicode" => (1100.0, 700.0, Some((780.0, 500.0))),
        "leet" => (1140.0, 720.0, Some((820.0, 540.0))),
        _ => (620.0, 344.0, None),
    }
}

#[tauri::command]
pub fn window_layout(window: WebviewWindow, screen: &str) -> tauri::Result<()> {
    let (mut width, mut height, min) = layout_of(screen);
    if window.is_maximized()? {
        window.unmaximize()?;
    }
    // En una pantalla pequeña (o muy ampliada) la ventana no debe salirse.
    if let Some(monitor) = window.current_monitor()? {
        let area = monitor
            .work_area()
            .size
            .to_logical::<f64>(monitor.scale_factor());
        width = width.min(area.width);
        height = height.min(area.height);
    }
    window.set_min_size(min.map(|(w, h)| LogicalSize::new(w.min(width), h.min(height))))?;
    window.set_resizable(min.is_some())?;
    window.set_maximizable(min.is_some())?;
    window.set_size(LogicalSize::new(width, height))?;
    window.center()
}

#[cfg(test)]
mod tests {
    #[test]
    fn las_pantallas_usan_los_tamanos_de_la_app_java() {
        assert_eq!(super::layout_of("launcher"), (620.0, 344.0, None));
        assert_eq!(super::layout_of("leet").2, Some((820.0, 540.0)));
    }
}
