## Resumen

<!-- Qué cambia y por qué. Enlaza el issue si existe, por ejemplo: Closes #123 -->

## Tipo de cambio

- [ ] Corrección de error
- [ ] Nueva funcionalidad
- [ ] Documentación
- [ ] Rendimiento o refactorización
- [ ] Seguridad (si es una vulnerabilidad, no abras este PR: usa el reporte privado de [SECURITY.md](../SECURITY.md))

## Comprobaciones

- [ ] Desde `app/`: `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, `npm run check`, `npm test` y `npm run build`
- [ ] Los textos nuevos están en español y en inglés (si aplica)
- [ ] Los fixtures solo cambian si el cambio de comportamiento es a propósito
- [ ] El diff no contiene rutas de equipo, nombres de usuario ni datos personales
- [ ] La documentación afectada está actualizada
