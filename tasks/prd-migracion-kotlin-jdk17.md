# PRD: Migración de Kotlin 2.5.0 con JDK 17 para el compilador

**Estado (28-12-2026):** implementado en el árbol de trabajo, sin commit ni push. Opción aprobada: **C2**. Falta el `npm run build:exe` final y `tools\e2e.ps1` (fase F6, con autorización ya dada). Los puntos marcados «pendiente» en §8 y §10 no están verificados.

## 1. Resumen

Dependabot propone subir `kotlin-compiler` de 2.4.21 a 2.5.0 (commit `6712a9a`). Kotlin 2.5 exige que su compilador se ejecute con JDK 17 o superior. CodeBench declara JDK 11 como mínimo para Java, y `AGENTS.md` obligaba a conservar esa compatibilidad al actualizar Kotlin. Con 2.5.0 y JDK 11, cuatro pruebas de Kotlin fallaban con error de compilación.

**Decisión aprobada: opción C2.** El compilador de Kotlin se ejecuta con el primer JDK 17 o posterior que encuentre la app, y el programa del usuario sigue ejecutándose con el JDK que él elige. Java sigue con JDK 11. La selección es automática: si no hay JDK 17, Kotlin no se ofrece en la interfaz.

## 2. Contexto verificado

- **App Java (referencia de comportamiento):** `src/codebench/engine/Compiler.java` lanza `<jdk>/bin/javaw -cp <lib>/* org.jetbrains.kotlin.cli.jvm.K2JVMCompiler` con el JDK del compilador. `Environment.java` fija `KOTLIN_VERSION = "2.5.0"`.
- **App Rust:** `app/crates/core/src/engine/mod.rs` hace lo mismo. `tools.rs` localiza `kotlinc` en `KOTLIN_HOME` o en el `PATH`, y el JDK compilador con `kotlin_compiler`. La app Rust no fija la versión de `kotlinc` (P-7).
- **Dependencias:** `tools/dependencies/pom.xml` define `kotlin.version = 2.5.0`. `tools/restore-lib.ps1` ya borra los JAR anteriores y deja `lib/` con un único juego (11 JAR).
- **Medido con kotlinc 2.5.0:**
  - Con JDK 11 y sin opción, el compilador falla: «running Kotlin compiler using JDK 11 will not be supported…».
  - `-Xjdk-release=N` existe y equivale a `javac --release N`. Con `-Xjdk-release` no se puede usar `-jvm-target 1.8` («conflicts with»), por eso el bytecode pasa a la versión del release (55 para 11).
  - Compilado con JDK 17 y ejecutado con JDK 11 (`-Xjdk-release=11`), el programa imprime `hola 42` y su versión de clase es 55.
  - `HexFormat` (API de JDK 17) falla con `-Xjdk-release=11`, que es el comportamiento esperado.
  - Con JDK 24, kotlinc imprime cuatro líneas `WARNING: … sun.misc.Unsafe` en stderr en cada compilación. Con `--sun-misc-unsafe-memory-access=allow` no imprime ninguna.
  - JDK 17 y JDK 19 rechazan `--sun-misc-unsafe-memory-access=allow` con «Unrecognized option».
- **Fecha de retirada del flag `-Xallow-pre-17-runtime-jdk` (Q6, confirmada):** el compilador dice «only work until Kotlin 2.5.20-Beta1», la guía oficial de JetBrains dice que JDK 17 pasa a ser el mínimo en 2.5.20-Beta1, y las notas de 2.5 dicen 2.5.20. Se toma la fecha más temprana: **2.5.20-Beta1**.
- **Documentación de la opción de JVM:** `--sun-misc-unsafe-memory-access=allow` figura en la página `java.md` del repositorio de OpenJDK (consultada con Context7, `/openjdk/jdk`): `allow` permite usar los métodos de memoria sin avisos, y el valor por defecto es `warn`.
- **JDK disponibles en esta máquina:** 11.0.29 (Adoptium, primero en el `PATH`), 17.0.7 (`JAVA_HOME`), 18, 19, 24.

## 3. Problemas identificados

| ID | Problema | Evidencia | Estado |
|----|----------|-----------|--------|
| P-1 | Conflicto de reglas: `AGENTS.md` exigía JDK 11; Kotlin 2.5 exige JDK 17 para el compilador. | `AGENTS.md`, README | **Resuelto**: regla actualizada con aprobación (Q2). |
| P-2 | Kotlin 2.5.0 con JDK 11 no compila. | Cuatro pruebas de `cargo test` (engine, program, submit, sample) | **Resuelto**: compilador con JDK 17; las cuatro pasan. |
| P-3 | Mezcla de versiones en `lib/`. | `restore-lib.ps1` no borraba JAR antiguos | **Resuelto**: el script reemplaza `lib/`; quedan 11 JAR de 2.5.0. |
| P-4 | La versión de Kotlin está en dos sitios (`KOTLIN_VERSION` y `pom.xml`). | Ambos en 2.5.0 | **Parcial**: sincronizados a mano; falta la comprobación automática (FR-5). |
| P-5 | Las pruebas Kotlin tomaban el primer JDK del `PATH`. | `PATH` tiene JDK 11 antes que JDK 17 | **Resuelto**: `kotlin_compiler()` elige un JDK 17+ en las pruebas. |
| P-6 | Kotlin 2.5 puede cambiar diagnósticos e inferencia. | Matriz de §8 | **Parcial**: la prueba de línea de error pasa con 2.5; no hay corpus para comparar (F5, US-008). |
| P-7 | La app Rust no fija versión de `kotlinc`. | `tools.rs`, `find_kotlinc` | **Abierto**: sin cambio, es el comportamiento anterior. |
| P-8 | JDK 24 imprime avisos `sun.misc.Unsafe` en cada compilación de Kotlin, que llegarían a la salida del usuario. | Medido (§2) | **Resuelto**: opción de JVM solo con JDK 24 o posterior, en Java y en Rust. |
| P-9 | El disco de la máquina de desarrollo se llenó durante `cargo test`; cada `kotlin_home` copia 77 MB de `lib/`. | Error `StorageFull` en cuatro pruebas | **Mitigado en el entorno**: se borró `app/target/debug/incremental` (caché regenerable). Las pruebas pasan con 3 GB libres. |

## 4. Opciones de compatibilidad y decisión

| Opción | Qué hace | Kotlin con solo JDK 11 | Estado |
|--------|----------|------------------------|--------|
| A. Mantener 2.4.21 | No integrar 2.5.0. | Funciona | Descartada |
| B. 2.5.0 con `-Xallow-pre-17-runtime-jdk` | Suprime el error con un flag temporal. | Funciona | Descartada: el flag se retira en 2.5.20-Beta1. |
| C1. JDK ≥17 para compilar y ejecutar Kotlin | Kotlin se ejecuta siempre con JDK 17+. | No funciona | Descartada: cambia el JVM de ejecución frente a Java. |
| **C2. JDK ≥17 solo para compilar Kotlin** | El compilador usa JDK 17+ (`-jdk-home`); el programa usa el JDK elegido por el usuario; `-Xjdk-release` ajusta la API al JDK de ejecución. | No funciona sin JDK 17 instalado | **Elegida** |
| D. Subir el mínimo a JDK 17 en toda la app | Cambia el requisito para Java también. | No funciona | Descartada: Java no lo necesita. |

**Respuesta Q1 («d»):** confirmada por el usuario como C2, no como D. Motivo: la respuesta a Q3 («desactivar Kotlin en la interfaz» si solo hay JDK 11) solo tiene sentido si Java sigue funcionando con JDK 11.

## 5. Objetivos

- **G1.** Kotlin 2.5.0 compila y ejecuta soluciones en la app Java y en la app Rust. *Cumplido en pruebas y en Java; e2e pendiente.*
- **G2.** Ningún usuario que hoy usa Java con JDK 11 pierde la funcionalidad de Java. *Cumplido: `javac --release 11` y las comprobaciones Java pasan.*
- **G3.** `lib/` contiene un único conjunto de JAR de Kotlin, el de la versión declarada. *Cumplido.*
- **G4.** Java y Rust dan los mismos veredictos para las mismas soluciones Kotlin. *Parcial: las pruebas de veredicto Kotlin pasan en Rust; la comparación con Java sobre un corpus no se ha hecho.*
- **G5.** README, `app/README.md`, `AGENTS.md`, `docs/USO.md` y `docs/decisiones-stack.md` describen el requisito real. *Cumplido.*

## 6. Alcance y no objetivos

**Dentro del alcance:** el compilador de Kotlin y sus JAR; la selección del JDK para Kotlin en ambas apps; la interfaz (ocultar Kotlin sin JDK 17); las pruebas de Kotlin; los textos de error; la documentación del requisito.

**Fuera del alcance:**
- Cambiar `javac --release 11` para Java.
- Cambiar `languageVersion` o `apiVersion` de Kotlin.
- Actualizar otras dependencias (SQLite JDBC, SLF4J, npm, Cargo).
- Hacer commit o push sin que lo pidas.
- Ejecutar `tools\e2e.ps1` fuera de la fase F6. Está autorizado (Q5) solo para esa fase.

## 7. Requisitos funcionales

- **FR-1.** Si el usuario elige Kotlin y no hay un JDK 17 o posterior, la app no lo ofrece en la interfaz. Si la sesión ya está en Kotlin, la app no lo cambia en silencio, y al compilar muestra `engine.noKotlinJdk`. *Cumplido (Java y Rust; prueba `sin_jdk_17_para_kotlin_se_explica_con_el_boton_de_jdk`).*
- **FR-2.** El compilador de Kotlin se lanza con `-jdk-home` apuntando al JDK 17+ elegido automáticamente. *Cumplido.*
- **FR-3.** *(Modificado.)* El bytecode sigue la versión del JDK de ejecución: `-Xjdk-release=min(JDK de ejecución, JDK compilador)` cuando es 9 o superior. El PRD original pedía `-jvm-target 1.8`, pero kotlinc 2.5 no admite esa opción junto a `-Xjdk-release`. *Cumplido; medido: versión de clase 55 con release 11.*
- **FR-4.** Tras `restore-lib.ps1`, `lib/` contiene solo los JAR de la versión declarada. *Cumplido: el script reemplaza el contenido de `lib/`, y `lib/` queda con 11 JAR de 2.5.0.*
- **FR-5.** `KOTLIN_VERSION` en `Environment.java` coincide con `kotlin.version` del pom. *Parcial: coinciden hoy, pero no hay una comprobación automática.*
- **FR-6.** Los errores de kotlinc 2.5 se reconocen en `diagnostics.rs` y en `CompileDiagnostics.java`. *Parcial: la prueba de línea de error con kotlinc 2.5 pasa; falta un fixture dedicado con la salida guardada.*
- **FR-7.** Las pruebas Kotlin de Rust eligen un JDK 17+ sin depender del primero del `PATH`. *Cumplido.*
- **FR-8.** La documentación refleja la decisión: README, `app/README.md`, `docs/USO.md`, `docs/decisiones-stack.md` y `AGENTS.md` (regla de JDK, aprobada en Q2). *Cumplido.*
- **FR-9.** Con JDK 24 o posterior, kotlinc se ejecuta con `--sun-misc-unsafe-memory-access=allow`. Con versiones anteriores la opción no se pasa. *Cumplido (Java y Rust); medido: sin líneas de aviso con la opción, y JDK 17/19 la rechazan.*
- **FR-10.** Java no cambia: el JDK de ejecución sigue siendo el elegido por el usuario. *Cumplido.*

## 8. Matriz de compatibilidad

| Combinación | Esperado | Resultado |
|-------------|----------|-----------|
| Java 11 + Kotlin 2.4.21 | Funciona (estado anterior) | No medido en esta sesión. |
| Java 11 + Kotlin 2.5.0, sin opción | Error de compilación | **Observado**: el error aparece. |
| Java 11 + Kotlin 2.5.0 + `-Xallow-pre-17-runtime-jdk` | Compila (opción B) | No aplica: B está descartada. |
| Compilador JDK 17, ejecución JDK 11 (C2) | Compila y ejecuta | **Medido**: `hola 42`, versión de clase 55; pruebas Rust de Kotlin en verde con este par. |
| Compilador JDK 17, ejecución JDK 17 | Compila y ejecuta | Pendiente: no medido de forma aislada; el e2e lo cubre. |
| Compilador JDK 24, `-Xjdk-release=11` | Compila sin avisos | **Medido**: compila; con la opción, 0 líneas de aviso (sin ella, 4). |
| JDK 17 y 19 con `--sun-misc-unsafe-memory-access` | Rechazan la opción | **Medido**: «Unrecognized option». Por eso se pasa solo con JDK 24+. |
| Bytecode generado con ejecución JDK 11 | Versión de clase 55 | **Medido**: 55. |
| Bytecode con ejecución JDK 8 | Versión de clase 52 (sin `-Xjdk-release`) | Pendiente. |
| `kotlin-stdlib` 2.5.0 en JDK 11 | Carga sin error | **Medido**: el programa de prueba se ejecuta. |
| `javac --release 11` con `lib/*` 2.5.0 en el classpath | Compila `src/` y los `tools/*Check.java` | **Medido**: exit 0 (tras los últimos cambios Java). |
| App Rust con kotlinc 2.5 y sin JDK 17 | Mensaje claro, sin `CompileError` genérico | **Medido**: prueba `sin_jdk_17…` en verde. |
| Diagnósticos de kotlinc 2.5 | Línea correcta | **Medido**: la prueba `kotlin_compila_ejecuta_y_prueba` comprueba la línea 2. |
| Tiempo de compilación 2.4.21 frente a 2.5.0 | Se registra; sin objetivo | No medido. |

## 9. Plan por fases

- **F0. Decisión.** *Hecho:* C2 aprobada; registrada en `docs/decisiones-stack.md`.
- **F1. Medición.** *Hecho en lo esencial:* §8, salvo las filas marcadas como pendientes o no medidas.
- **F2. Dependencias.** *Hecho:* pom a 2.5.0; `restore-lib.ps1` reemplaza `lib/`; `KOTLIN_VERSION` sincronizado a mano.
- **F3. Java.** *Hecho:* `Toolchain.getMajorVersion`, `JdkLocator.kotlinCompiler`, `Environment` (compilador, `-Xjdk-release`, opción JDK 24), `Compiler.java`, `MainWindow` (Kotlin oculto sin JDK 17), textos `engine.noKotlinJdk`. Checks Java en verde (17 ejecuciones, sin fallos) y `GoldenDump` ejecutado: `app/i18n` solo añade la clave nueva; los fixtures no cambian.
- **F4. Rust.** *Hecho:* `tools::kotlin_compiler`, `Environment.kotlin_compiler`, `compile()` con el JDK compilador, `kotlin_ready` como comando Tauri, Leet y diálogo del juez ocultan Kotlin sin JDK 17, pruebas con `kotlin_compiler()`, pruebas unitarias nuevas. Se añadió a `fixtures.rs` el recuento de claves (462 → 463). *Puerta: `cargo test --workspace` en verde.*
- **F5. Regresión.** *No realizada:* no existe `workspace/submissions` ni `workspace/judge` en el repositorio. Los veredictos se comprueban con las pruebas de `tests/` y no con soluciones guardadas por el usuario.
- **F6. Cierre.** *Pendiente:* `npm run build:exe` y `tools\e2e.ps1` (autorizado). Cerrar CodeBench antes de ejecutar e2e.

## 10. Historias de usuario

### US-001: Registrar la decisión de compatibilidad
**Descripción:** Como mantenedor, quiero la decisión registrada para saber qué JDK exige Kotlin.

**Criterios de aceptación:**
- [x] `docs/decisiones-stack.md` tiene la sección «Kotlin 2.5 y JDK» con la opción, la fecha y el motivo.
- [x] `AGENTS.md` y el README cambiaron con la aprobación del usuario (Q2).
- [x] No aplica `.github/dependabot.yml` (no se eligió A).

### US-002: Medir la matriz de compatibilidad
**Descripción:** Como mantenedor, quiero medir Kotlin 2.5.0 en cada JDK para decidir con datos.

**Criterios de aceptación:**
- [ ] Todas las filas de la matriz de §8 tienen resultado medido o un motivo. *Pendiente en tres filas: 2.4.21 de referencia, JDK 17 como ejecutor, bytecode con JDK 8; y el tiempo de compilación.*
- [x] Un programa Kotlin de muestra genera bytecode de versión 55 con release 11.

### US-003: Dejar `lib/` con un único juego de Kotlin
**Descripción:** Como mantenedor, quiero que `lib/` no mezcle versiones de Kotlin.

**Criterios de aceptación:**
- [x] `restore-lib.ps1` reemplaza el contenido de `lib/` (no mezcla versiones).
- [x] Tras ejecutarlo, `lib/` contiene solo JAR de 2.5.0 (11 archivos).
- [ ] `Environment.KOTLIN_VERSION` se comprueba automáticamente contra `kotlin.version` del pom. *Pendiente (FR-5).*

### US-004: Java elige un JDK adecuado para Kotlin
**Descripción:** Como usuario de la app Java, quiero que Kotlin use un JDK válido, y que Java siga funcionando igual.

**Criterios de aceptación:**
- [x] Con JDK 11 solo, Kotlin no aparece en la lista de lenguajes (salvo que sea la sesión abierta).
- [x] Sin JDK adecuado, el mensaje `engine.noKotlinJdk` está localizado (es y en).
- [x] Java no cambia: las comprobaciones Java siguen en verde.

### US-005: Rust compila Kotlin con el JDK adecuado
**Descripción:** Como usuario de la app Rust, quiero que Kotlin compile con un JDK válido y un error claro si no hay ninguno.

**Criterios de aceptación:**
- [x] `engine/mod.rs` pasa `-jdk-home` con el JDK 17+ elegido.
- [x] El texto de error está en `app/i18n/es.json` y `en.json`, regenerados con `GoldenDump`.
- [x] Una prueba sin JDK 17 devuelve `CompileError` con el mensaje «JDK 17» (`sin_jdk_17_para_kotlin_se_explica_con_el_boton_de_jdk`).

### US-006: Pruebas Kotlin estables en Rust
**Descripción:** Como mantenedor, quiero que las pruebas Kotlin no dependan del orden del `PATH`.

**Criterios de aceptación:**
- [x] Las pruebas Kotlin usan un JDK 17+ (`common::kotlin_compiler`), no el primero del `PATH`.
- [x] `cargo test --workspace` pasa (ver §11).
- [x] No queda `-Xallow-pre-17-runtime-jdk` en el código.

### US-007: Diagnósticos de kotlinc 2.5
**Descripción:** Como usuario, quiero que los errores de compilación de Kotlin 2.5 se muestren en la línea correcta.

**Criterios de aceptación:**
- [ ] Un fixture con salida guardada de kotlinc 2.5 lo reconoce `diagnostics.rs`. *Pendiente: hoy se cubre con la prueba de integración.*
- [ ] `CompileDiagnostics.java` lo reconoce con el mismo fixture. *Pendiente.*

### US-008: Regresión con soluciones Kotlin existentes
**Descripción:** Como usuario, quiero que mis soluciones guardadas den el mismo veredicto tras la migración.

**Criterios de aceptación:**
- [ ] Los veredictos del corpus son iguales antes y después. *No realizado: no hay corpus en el repositorio.*

### US-009: Verificación final
**Descripción:** Como mantenedor, quiero cumplir los gates antes de entregar el ejecutable.

**Criterios de aceptación:**
- [x] Gates de §11 pasan (ver resultados).
- [ ] `npm run build:exe` termina sin errores. *Pendiente.*
- [ ] `tools\e2e.ps1` se ejecuta con autorización. *Autorizado; pendiente de ejecutar.*

## 11. Quality Gates

Deben pasar en cada historia:

- En `app/`: `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, `npm run check`, `npm test`, `npm run build`.
- Java: `javac --release 11 -encoding UTF-8 -cp 'lib/*'` con las fuentes de `src/` y los `tools/*Check.java`, y después los `*Check` del README.
- Pruebas Kotlin con JDK 17 como compilador. Con JDK 11 solo como ejecutor.

Antes de entregar el `.exe` (solo en US-009): `npm run build:exe`, y `tools\e2e.ps1` con autorización.

Verificación en navegador: no aplica en este PRD. Sí cambia la lista de lenguajes de la interfaz, y lo cubren las pruebas de Svelte (`Leet.test.ts`, `JudgeDialog.test.ts`).

## 12. Riesgos

| ID | Riesgo | Mitigación | Estado |
|----|--------|------------|--------|
| R1 | Usuarios con solo JDK 11 no ven Kotlin. | Kotlin oculto con mensaje localizado (FR-1); README y `docs/USO.md` lo explican. | Mitigado; la ayuda de la interfaz (`ayuda/`) no lo menciona. |
| R2 | El flag `-Xallow-pre-17-runtime-jdk` caduca en 2.5.20-Beta1. | No se usa (C2). | Eliminado. |
| R3 | Kotlin 2.5 cambia veredictos de soluciones existentes. | F5 con corpus. | **Abierto**: no hay corpus en el repositorio. |
| R4 | `KOTLIN_VERSION` y el pom se desincronizan. | Sincronizados; falta la comprobación (FR-5). | Parcial. |
| R5 | Mezcla de JAR en `lib/`. | `restore-lib.ps1` reemplaza `lib/`. | Eliminado. |
| R6 | Fechas de retirada del flag distintas entre fuentes. | Se toma 2.5.20-Beta1 (Q6). | Resuelto. |
| R7 | Si Kotlin se ejecutara en JDK 17 (C1), cambiarían las métricas frente a Java. | Se eligió C2. | Eliminado. |
| R8 | La app Rust no fija `kotlinc`, así que su versión depende del usuario. | Sin cambio (P-7). | Abierto. |
| R9 | Opción de JVM de JDK 24 desconocida en JDK 23 o anteriores. | Solo se pasa con JDK 24 o posterior; JDK 17 y 19 comprobados. JDK 21 a 23 no se han probado. | Mitigado; falta probar JDK 21 a 23. |
| R10 | Cada prueba Kotlin copia 77 MB de `lib/` y el disco se llena. | Caché de Cargo borrada en esta máquina. | Abierto: conviene reducir la copia (p. ej. enlaces o una sola copia compartida). |

## 13. Métricas de éxito y Definición de hecho

- Pruebas Rust: 0 fallos con JDK 17 como compilador de Kotlin (ver §11).
- Veredictos Kotlin del corpus iguales en Java y Rust: **no comprobado**, sin corpus.
- `lib/` con un único juego de Kotlin: **cumplido**.
- Tiempo de compilación Kotlin medido antes y después: **no medido**.
- La historia está hecha cuando cumple sus criterios, sus gates pasan y la decisión está registrada: **cumplido para US-001, US-004, US-005, US-006; parcial para el resto**.

## 14. Preguntas (respondidas)

- **Q1. Opción de compatibilidad.** Respuesta: «d», confirmada por el usuario como **C2** (no D).
- **Q2. Regla de `AGENTS.md` y README.** Respuesta: sí. Hecho.
- **Q3. Usuario con solo JDK 11 que elige Kotlin.** Respuesta: desactivar Kotlin en la interfaz. Hecho (Leet y diálogo del juez; si la sesión ya es Kotlin, se mantiene y se explica con `engine.noKotlinJdk`).
- **Q4. Aviso de `kotlinc` 2.5 con JDK anterior a 17.** Respuesta: el error debe evitarse sin que el usuario lo vea. Hecho: la app elige el JDK 17+ sola, y Kotlin solo se ofrece cuando hay uno.
- **Q5. Ejecutar `tools\e2e.ps1` en F6.** Respuesta: sí, autorizado para la fase final.
- **Q6. Fecha de retirada del flag.** Confirmada: **2.5.20-Beta1** como fecha más temprana (ver §2).

## 15. Fuentes

- Documentación de Kotlin, «Upgrading to JDK 17 or later»: https://github.com/jetbrains/kotlin/blob/master/docs/transitions/upgrading-to-jdk17.md
- Notas de Kotlin 2.5: https://kotlinlang.org/docs/whatsnew25.html
- Documentación de OpenJDK, opciones de `java` (`--sun-misc-unsafe-memory-access`): https://github.com/openjdk/jdk/blob/master/src/java.base/share/man/java.md (consultada con Context7, `/openjdk/jdk`).
- Fuentes secundarias sobre 2.5.0 (no oficiales, no usadas para decidir): https://www.techprovidence.com/kotlin-2-5-0-wasm-stable-jdk-17/ y https://daily.steinslab.io/en/lang/2026-12-02-kotlin-2-5-release/
- Evidencia local: salidas de `cargo test --workspace`, `javac --release 11`, las comprobaciones Java y las mediciones de §2 y §8 (sesión del 28-12-2026).
