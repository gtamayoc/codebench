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
