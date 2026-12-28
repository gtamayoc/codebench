## Resumen

<!-- Qué cambia y por qué. Enlaza el issue si existe, por ejemplo: Closes #123 -->

## Tipo de cambio

- [ ] Corrección de error
- [ ] Nueva funcionalidad
- [ ] Documentación
- [ ] Rendimiento o refactorización
- [ ] Seguridad (si es una vulnerabilidad, no abras este PR: usa el reporte privado de [SECURITY.md](../SECURITY.md))

## Comprobaciones

- [ ] Versión Rust (si tocaste `app/`): `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, `npm run check`, `npm test` y `npm run build`
- [ ] Versión Java (si tocaste `src/` o `tools/`): compila con `javac --release 11` y ejecuta las comprobaciones del README
- [ ] Los textos de `app/i18n/` y los fixtures se regeneraron con `tools/GoldenDump.java` (si aplica)
- [ ] El diff no contiene rutas de equipo, nombres de usuario ni datos personales
- [ ] La documentación afectada está actualizada
