# Decisiones de stack (Fase 0)

## Lenguaje de la aplicación
- **Java 11+** (JDK local instalado: Temurin 11.0.29). Compatible con versiones superiores.

## Interfaz gráfica: Swing
- **Elegido:** Swing (incluido en el JDK).
- **Descartado:** JavaFX. Temurin no incluye JavaFX, obligaría a añadir dependencias externas y un runtime mayor, lo que contradice "evitar dependencias innecesarias" (sección 9) y "ejecutable ligero" (sección 5).
- Swing cubre paneles redimensionables (`JSplitPane`), ventana centrada y `JTextArea`, suficientes para el editor de las fases 3 y 10.

## Ejecución de código
- `ProcessBuilder` con procesos independientes (sección 5 del PRD).
- Compilación con `javac` del JDK local. La ruta del JDK se detecta en el lanzador (fase 1).

## Persistencia
- **Pendiente de decisión definitiva en la fase 6.**
- Opción preferida: archivos JSON locales con una implementación propia mínima, sin dependencias.
- SQLite queda como alternativa si el volumen de datos lo justifica.

## Dependencias externas
- **Ninguna** en esta fase. Si una fase posterior necesita una librería, se documenta aquí con su motivo antes de añadirla.

## Estructura de paquetes
```
src/codebench/
  Main.java        punto de entrada
  ui/              interfaz Swing (fase 1 en adelante)
  engine/          compilación y ejecución (fase 2)
  tests/           casos de prueba y generador (fases 4 y 9)
  metrics/         medición de runtime, memoria y CPU (fase 5)
  storage/         persistencia local (fase 6)
  config/          configuración de lenguajes y JDK (fase 8)
```
Los paquetes se crean en la fase que los necesita; en esta fase solo existe `Main.java`.

## Kotlin 2.5 y JDK
- **Decisión (28-12-2026):** opción C2 del PRD `tasks/prd-migracion-kotlin-jdk17.md`. Kotlin 2.5.0 usa un JDK 17 o posterior para ejecutar su compilador (`-jdk-home`). El programa se ejecuta con el JDK que elige el usuario. Java sigue con JDK 11 o posterior.
- **Motivo:** kotlinc 2.5 rechaza un compilador anterior a JDK 17 salvo con `-Xallow-pre-17-runtime-jdk`, y esa opción se retira antes de 2.5.20 (el mensaje del compilador indica 2.5.20-Beta1; se usa la fecha más temprana). Subir el mínimo de toda la app a JDK 17 obligaría a Java a usar JDK 17 sin necesidad. Usar JDK 17 también para ejecutar los programas Kotlin cambiaría el JVM frente al de Java y haría no comparables las mediciones.
- **Selección automática:** el primer JDK 17 o posterior de la lista de la app (`PATH`, `JAVA_HOME` y carpetas añadidas). Sin él, Kotlin no se ofrece en la interfaz, salvo que sea el lenguaje de la sesión abierta, para no cambiarlo en silencio.
- **Bytecode:** `-Xjdk-release=min(JDK de ejecución, JDK compilador)`, igual que `javac --release`. Esto sustituye el `-jvm-target 1.8` previsto en el PRD: kotlinc 2.5 no admite `-Xjdk-release` y `-jvm-target 1.8` a la vez. Con JDK 11 el bytecode es de versión 55; con JDK 8 no se pasa la opción y queda el valor por defecto de Kotlin.
- **JDK 24:** kotlinc se ejecuta con `--sun-misc-unsafe-memory-access=allow`, porque JDK 24 escribe cuatro avisos en stderr en cada compilación. JDK 17 y 19 no reconocen esa opción y no arrancan si se pasa, por eso solo se usa con JDK 24 o posterior.
- **Versión:** Kotlin 2.5.0 en `tools/dependencies/pom.xml` y `KOTLIN_VERSION` en `Environment.java`.
