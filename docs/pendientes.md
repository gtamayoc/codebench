# Pendientes

Lo que sigue abierto de los planes de 2026, comprobado en el código el 29-12-2026. Los planes están en el historial de Git, en la etiqueta `java-final`; «Origen» dice en cuál.

## Por corregir

| Qué | Origen |
| --- | --- |
| Los errores de datos tipados están fijos y en dos idiomas a la vez («Complete signature / complete la firma»), en `app/crates/core/src/typed.rs`. Deberían salir de `app/i18n/`. | `prd-modo-leet.md`, `PRD_RUST_BEST_PRACTICES.md` |
| Si el archivo de envíos de un problema está dañado, los envíos siguientes dan veredicto pero no se guardan. El archivo se conserva. | `prd-rust-opt-juez.md` |
| «Generar casos propios…» se puede pulsar aunque la firma no lo admita, y entonces avisa. Debería estar desactivado, con el motivo. | `prd-modo-leet.md`, US-013 |
| Hay comentarios del código que citan archivos de la app Java (`Theme.java`, `Harness.java`, `Markdown.java`…). Solo existen en `java-final`. | Retirada de la app Java |

## Sin comprobar

| Qué | Origen |
| --- | --- |
| Un enlace simbólico a un archivo de fuera del proyecto. La prueba existe, pero está ignorada: crear el enlace necesita un permiso de Windows. Con carpetas enlazadas sí está probado. | `prd-rust-opt-proyecto-onlicode.md` |
| Un fallo en el hilo de la ventana (`window_layout` y el arranque). | `RUST_AUDIT_REPORT.md`, 7.5 |
| Kotlin con una distribución de `kotlinc` instalada, con JDK 21 a 23 como compilador y con JDK 8 como ejecutor. | `prd-migracion-kotlin-jdk17.md` |
| La aceptación en GitHub. En la primera ejecución (29-12-2026) pasaron la interfaz y las pruebas de Rust, pero la aceptación falló: parece que la página del `.exe` no llega a abrirse allí. Hasta que pase no hay paquete para descargar. En un equipo local pasa. | Integración continua |
| La lista «Lo que hay que mirar a mano» de [ACEPTACION.md](ACEPTACION.md). | `prd-rust-migration.md` |

## Por decidir

| Qué | Origen |
| --- | --- |
| Más tipos en la firma: `int[][]`, `long`, `double` y `List<…>`. Sin ellos, muchos problemas de LeetCode no se pueden enviar. | `prd-leet-ejecutar-enviar.md` |
| Comparar «en cualquier orden». Hoy un problema que lo admita puede dar un falso «Respuesta incorrecta». | `prd-leet-ejecutar-enviar.md` |
| Entrada por teclado en la consola de OnliCode. | `prd-launcher-onlicode.md` |
| Tema claro para toda la aplicación. | `prd-ui-optimizacion.md` |
| Renombrar y eliminar notas desde su panel. Hoy se hace desde el explorador. | `prd-notas-markdown.md` |
