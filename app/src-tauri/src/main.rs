#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod commands;
mod state;

use std::time::Duration;

use codebench_core::alert;
use codebench_core::data_dir::DataDir;

use commands::{judge, leet, notes, onli, shell};
use state::App;
use tauri::WebviewWindowBuilder;

/// Sin GPU la memoria con Leet abierto baja de 125 a 75 MB y teclear tarda lo mismo
/// (`tasks/rust-linea-base.md`). Lo de `--disable-features` es lo que wry pasa por su cuenta
/// y se pierde al dar argumentos propios.
const BROWSER_ARGS: &str =
    "--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection --disable-gpu";
/// Aviso previo a los textos: aún no hay carpeta de datos, así que no se puede leer el idioma.
const NO_DATA_DIR: &str = "No hay una carpeta donde guardar los datos de CodeBench.";
/// Unos cinco segundos de margen para abrir la ventana.
const WINDOW_ATTEMPTS: u32 = 20;
const WINDOW_RETRY: Duration = Duration::from_millis(250);

fn main() {
    // Sin carpeta de datos no hay registro donde escribir: el aviso del sistema es lo único que ve la persona.
    let Ok(data) = DataDir::for_current_exe() else {
        alert::error("CodeBench", NO_DATA_DIR);
        return;
    };
    let log = data.log();
    // Como los lanzadores de Java: las rutas relativas guardadas cuelgan de la carpeta de datos.
    if let Err(error) = std::env::set_current_dir(&data.root) {
        log.error(
            "No se pudo usar la carpeta de datos como carpeta de trabajo",
            error,
        );
    }
    let panic_log = log.clone();
    std::panic::set_hook(Box::new(move |panic| {
        panic_log.error("Fallo no controlado", panic);
    }));
    // La caché de la vista web se queda con los demás datos: el portable no deja nada en otro sitio.
    let webview_data = data.workspace().join("webview");
    let log_file = data.root.join("logs").join("codebench.log");
    let state = App::open(data);
    // Sin WebView2 no hay ventana: se dice con un aviso del sistema en vez de cerrarse en silencio.
    if let Err(error) = tauri::webview_version() {
        log.error("Falta WebView2", error);
        alert::error("CodeBench", state.texts.get("app.noWebView2"));
        return;
    }
    let failed = state
        .texts
        .get("app.startFailed")
        .replace("{0}", &log_file.display().to_string());
    let (setup_log, setup_failed) = (log.clone(), failed.clone());
    let started = tauri::Builder::default()
        .setup(move |app| {
            // Recién cerrada otra instancia, WebView2 puede tener aún ocupado su perfil: se reintenta.
            for attempt in 1..=WINDOW_ATTEMPTS {
                let window = &app.config().app.windows[0];
                let built =
                    WebviewWindowBuilder::from_config(app.handle(), window).and_then(|builder| {
                        builder
                            .data_directory(webview_data.clone())
                            .additional_browser_args(BROWSER_ARGS)
                            .build()
                    });
                let Err(error) = built else {
                    return Ok(());
                };
                if attempt == 1 || attempt == WINDOW_ATTEMPTS {
                    setup_log.error(
                        &format!("No se pudo abrir la ventana (intento {attempt})"),
                        error,
                    );
                }
                std::thread::sleep(WINDOW_RETRY);
            }
            alert::error("CodeBench", &setup_failed);
            std::process::exit(1);
        })
        .plugin(tauri_plugin_dialog::init())
        .manage(state)
        .invoke_handler(tauri::generate_handler![
            shell::boot,
            shell::set_last_mode,
            shell::window_layout,
            shell::pick_folder,
            shell::current_settings,
            shell::save_settings,
            onli::recent_projects,
            onli::open_project,
            onli::new_project,
            onli::check_project_name,
            onli::save_project_state,
            onli::project_tree,
            onli::open_file,
            onli::save_file,
            onli::check_new_entry,
            onli::check_rename,
            onli::create_entry,
            onli::rename_entry,
            onli::delete_entry,
            onli::hidden_files,
            onli::find_source,
            onli::run_file,
            onli::stop_run,
            leet::leet_start,
            leet::list_sessions,
            leet::open_session,
            leet::save_session,
            leet::close_session,
            leet::delete_session,
            leet::new_session,
            leet::sample_of,
            leet::import_problem,
            leet::fetch_problem,
            leet::leetcode_link,
            leet::read_clipboard,
            leet::parse_signature,
            leet::check_cases,
            leet::input_fields,
            leet::export_problem,
            leet::toolchains,
            leet::kotlin_ready,
            leet::add_jdk_folder,
            leet::run_solution,
            leet::run_cases,
            leet::check_generator,
            leet::generate_cases,
            leet::compare_versions,
            judge::judge_info,
            judge::judge_limits,
            judge::set_time_limit,
            judge::build_judge,
            judge::keep_judge,
            judge::submit_solution,
            judge::list_submissions,
            notes::list_notes,
            notes::read_note,
            notes::save_note,
            notes::create_note,
            notes::render_markdown,
            notes::task_box,
            notes::open_url,
            notes::notes_look,
            notes::set_notes_look,
        ])
        .run(tauri::generate_context!());
    if let Err(error) = started {
        log.error("No se pudo iniciar CodeBench", error);
        alert::error("CodeBench", &failed);
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn la_ventana_usa_el_fondo_del_tema() {
        let conf: serde_json::Value =
            serde_json::from_str(include_str!("../tauri.conf.json")).expect("JSON válido");
        assert_eq!(
            conf["app"]["windows"][0]["backgroundColor"],
            codebench_core::BACKGROUND
        );
    }
}
