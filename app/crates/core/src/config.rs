//! Ajustes de la aplicación (`workspace/config.json`).

use std::io;
use std::path::{self, Path, PathBuf};

use crate::files::{keep_damaged, read_text, write_data};
use crate::json::{self, Object, Value};
use crate::log::Log;

#[derive(Clone, Debug, PartialEq)]
pub struct Settings {
    /// `es` o `en`.
    pub language: String,
    /// `dark` o `light`.
    pub theme: String,
    /// De 8 a 32.
    pub editor_font_size: i32,
    /// De 2 a 8.
    pub tab_size: i32,
    pub word_wrap: bool,
    pub extra_jdk_folders: Vec<String>,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            language: "es".into(),
            theme: "dark".into(),
            editor_font_size: 13,
            tab_size: 4,
            word_wrap: false,
            extra_jdk_folders: Vec::new(),
        }
    }
}

impl Settings {
    /// Sin archivo, o con uno no válido, los valores predeterminados. Del no válido se guarda una copia.
    pub fn load(workspace: &Path, log: &Log) -> Self {
        let file = workspace.join("config.json");
        if !file.is_file() {
            return Self::default();
        }
        let parsed = read_text(&file)
            .map_err(|e| e.to_string())
            .and_then(|text| json::parse(&text).map_err(|e| e.to_string()))
            .and_then(|value| {
                value
                    .as_object()
                    .map(Self::from_json)
                    .ok_or_else(|| "no es un objeto".to_owned())
            });
        parsed.unwrap_or_else(|error| {
            // Se guarda una copia antes de usar la predeterminada: el siguiente cambio de ajustes reescribe config.json.
            let copied = std::fs::read(&file).and_then(|content| keep_damaged(&file, &content));
            if let Err(copy) = copied {
                log.error("No se pudo copiar la configuración dañada", copy);
            }
            log.error("Configuración no válida; se usa la predeterminada", error);
            Self::default()
        })
    }

    /// Guarda los ajustes, con los que están fuera de rango corregidos.
    ///
    /// # Errors
    /// Si no se puede escribir en la carpeta de datos. También se registra.
    pub fn save(&self, workspace: &Path, log: &Log) -> io::Result<()> {
        let result = write_data(
            &workspace.join("config.json"),
            &json::write(&self.to_json()),
        );
        if let Err(error) = &result {
            log.error("No se pudo guardar la configuración", error);
        }
        result
    }

    pub fn add_jdk_folder(&mut self, folder: &Path) {
        let folder = normalized(folder);
        if !self.extra_jdk_folders.contains(&folder) {
            self.extra_jdk_folders.push(folder);
        }
    }

    pub fn remove_jdk_folder(&mut self, folder: &Path) {
        let folder = normalized(folder);
        self.extra_jdk_folders.retain(|f| *f != folder);
    }

    /// Cada clave con un tipo inesperado se queda en su valor predeterminado.
    fn from_json(map: &Object) -> Self {
        let mut settings = Self::default();
        let text = |key: &str| map.get(key).and_then(Value::as_str);
        let number = |key: &str| map.get(key).and_then(Value::int_value);
        if let Some(language) = text("language") {
            settings.language = language.into();
        }
        if let Some(theme) = text("theme") {
            settings.theme = theme.into();
        }
        if let Some(size) = number("editorFontSize") {
            settings.editor_font_size = size;
        }
        if let Some(size) = number("tabSize") {
            settings.tab_size = size;
        }
        if let Some(Value::Bool(wrap)) = map.get("wordWrap") {
            settings.word_wrap = *wrap;
        }
        if let Some(folders) = map.get("extraJdkFolders").and_then(Value::as_array) {
            settings.extra_jdk_folders = folders
                .iter()
                .filter_map(Value::as_str)
                .map(|f| Path::new(f).components().collect::<PathBuf>())
                .map(|f| f.to_string_lossy().into_owned())
                .collect();
        }
        settings.clamped()
    }

    fn clamped(mut self) -> Self {
        if self.language != "en" {
            self.language = "es".into();
        }
        if self.theme != "light" {
            self.theme = "dark".into();
        }
        self.editor_font_size = self.editor_font_size.clamp(8, 32);
        self.tab_size = self.tab_size.clamp(2, 8);
        self
    }

    fn to_json(&self) -> Value {
        let settings = self.clone().clamped();
        let mut map = Object::new();
        map.insert("language", &settings.language);
        map.insert("theme", &settings.theme);
        map.insert("editorFontSize", settings.editor_font_size);
        map.insert("tabSize", settings.tab_size);
        map.insert("wordWrap", settings.word_wrap);
        map.insert(
            "extraJdkFolders",
            settings
                .extra_jdk_folders
                .iter()
                .map(Value::from)
                .collect::<Vec<_>>(),
        );
        map.into()
    }
}

/// Ruta absoluta y sin `.` ni `..`, como la guarda Java. Una relativa se completa con la carpeta actual del proceso.
fn normalized(folder: &Path) -> String {
    path::absolute(folder)
        .unwrap_or_else(|_| folder.to_path_buf())
        .to_string_lossy()
        .into_owned()
}
