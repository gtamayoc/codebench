#![expect(
    clippy::expect_used,
    reason = "un build script no tiene a quién devolver un error: un fallo debe detener la compilación con el mensaje que indica qué falta"
)]

fn main() {
    // `generate_context!` exige que la carpeta del frontend exista, incluso antes de `npm run build`.
    std::fs::create_dir_all("../dist").expect("no se pudo crear app/dist");

    // Al declarar los comandos de la app, los que no tengan permiso se rechazan. La lista es la de los permisos.
    let capability = std::fs::read_to_string("capabilities/default.json")
        .expect("no se pudo leer capabilities/default.json");
    let commands: Vec<&str> = capability
        .leak()
        .split('"')
        .filter_map(|text| text.strip_prefix("allow-"))
        .map(|command| &*command.replace('-', "_").leak())
        .collect();
    let manifest = tauri_build::AppManifest::new().commands(commands.leak());
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(manifest))
        .expect("falló la preparación de Tauri");
}
