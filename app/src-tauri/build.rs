fn main() {
    // `generate_context!` exige que la carpeta del frontend exista, incluso antes de `npm run build`.
    std::fs::create_dir_all("../dist").expect("no se pudo crear app/dist");
    tauri_build::build();
}
