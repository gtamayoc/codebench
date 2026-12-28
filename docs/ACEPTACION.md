# Criterios de aceptación (sección 11 del PRD)

Estado de cada criterio y la evidencia que lo respalda. Lo marcado como **no verificado en vivo** necesita usar la ventana con ratón y teclado; el motor sí se ha probado.

| # | Criterio | Estado | Evidencia |
|---|---|---|---|
| 1 | Se inicia mediante `CodeBench.bat` | Verificado (sin uso manual) | El lanzador compiló desde cero una copia del proyecto en otra carpeta y abrió la aplicación con las rutas de esa copia. Doble clic real: no verificado en vivo. |
| 2 | Permite escribir y ejecutar código Java | Verificado | Ejecución de una solución correcta: estado `OK` y salida esperada. |
| 3 | Permite probar múltiples entradas | Verificado | Tres casos en una sola ejecución; cada uno en su proceso. |
| 4 | Detecta resultados incorrectos | Verificado | Un caso con resultado esperado equivocado queda `FAILED`; los otros dos quedan `PASSED`. |
| 5 | Captura errores de compilación y ejecución | Verificado | Error de compilación: `COMPILE_ERROR` con la salida del compilador. Excepción en ejecución: `RUNTIME_ERROR` con el texto en stderr. Fase 10: los errores se muestran subrayados. |
| 6 | Muestra tiempo y memoria | Verificado en el motor | Runtime, heap usado y heap máximo presentes; compilación y ejecución medidas por separado. Lectura visual de los valores en la ventana: no verificada en vivo. |
| 7 | Permite ejecutar repetidamente una solución | Verificado en el motor | Comparación con 3 repeticiones; mediana y desviación estándar calculadas. Las 5 repeticiones de la ventana Comparar: no verificadas en vivo. |
| 8 | Permite comparar dos o más implementaciones | Verificado en el motor | Dos versiones comparadas, 2/2 casos aprobados en cada una. |
| 9 | Guarda el historial localmente | Verificado en la capa de datos | Dos registros escritos en SQLite y contados. Que cada ejecución de la ventana se registre: no verificado en vivo. |
| 10 | Una ejecución fallida no bloquea la aplicación | Verificado en el motor | Un bucle infinito se corta a los 2,6 s (límite de 2 s) con estado `TIMEOUT`; la siguiente ejecución funciona. La interfaz no bloqueada: no verificada en vivo. |
| 11 | Se puede utilizar sin conexión a Internet | Verificado | El uso normal no necesita red. La red solo se usa al pedir «Cargar ficha» con una URL `https` o al abrir un enlace en el navegador (US-017). Las pruebas usan solo `127.0.0.1`. Ayuda offline con búsqueda verificada (fase 11). |

## Pendiente de verificación en vivo

Estas comprobaciones necesitan la ventana real, con ratón y teclado:

- Arrastre del divisor y redimensionado con el ratón.
- Columna Veredicto de Comparar a 820 px.
- Cambio de idioma real al reiniciar.
- Atajos desde distintos focos.
- Navegación con Tab y foco visible.
- Doble clic en `CodeBench.bat` de extremo a extremo.

## No incluido

- **Gráficas** (mencionadas en el plan de la fase 12 pero no en los criterios de la sección 11): no se han implementado. Las métricas se muestran como valores numéricos en el panel de Rendimiento.
- **Análisis automático de complejidad** y **benchmarking avanzado**: la sección 10 del PRD los deja para versiones posteriores.

## `.exe` de Rust (US-025)

Recorrido del 2026-12-23 con `app\tools\e2e.ps1 -Workspace workspace`: el `.exe` se copia solo a una carpeta vacía, se abre en un escritorio de Windows aparte y la página se maneja por el puerto de depuración de WebView2. No usa tu ratón ni tu teclado. Todas las etapas pasaron.

| # | Criterio | Estado | Evidencia sobre el `.exe` |
|---|---|---|---|
| 1 | Se inicia | Verificado (sin doble clic real) | El lanzador abre Leet a 1140×720. |
| 2 | Escribe y ejecuta Java | Verificado | La muestra compila y se ejecuta. |
| 3 | Múltiples entradas | Verificado | 4 de 4 casos locales aprobados. |
| 4 | Resultados incorrectos | Verificado | Un resultado esperado cambiado deja ese caso como «Resultado distinto». |
| 5 | Errores de compilación y ejecución | Verificado | El error de compilación se muestra y se subraya; la excepción queda como error. |
| 6 | Tiempo y memoria | Verificado | Ejecutar `main` muestra tiempos y memoria. |
| 7 | Ejecución repetida | Verificado | Comparar repite cada versión y muestra mediana y desviación. |
| 8 | Comparar implementaciones | Verificado | Dos versiones guardadas y comparadas. |
| 9 | Historial local | Verificado | 7 filas en el historial SQLite. |
| 10 | Un fallo no bloquea | Verificado | Un bucle infinito se corta y la siguiente ejecución funciona. |
| 11 | Sin Internet | No probado desconectando la red | La red solo se usa en «Cargar ficha» y al abrir un enlace. |

Además:

- Cerrar y volver a abrir conserva código, versiones y casos.
- OnliCode abre un proyecto guardado con ruta relativa (arrancando desde otra carpeta), ejecuta Java y Python, y guarda y previsualiza una nota.
- Una copia de un `workspace/` de la app Java se abre en Rust, y Java vuelve a leer lo que Rust reescribe.
- Java lee la sesión creada desde cero por el `.exe` en el recorrido.
- Sin WebView2 aparece un aviso en lugar de cerrarse en silencio.
- 80 aperturas y cierres seguidos sin ningún aviso de error.

Sin verificar (necesita la ventana real): selectores nativos de carpeta y archivo, arrastre de divisores y redimensionado con el ratón, fluidez del desplazamiento sin GPU en tu pantalla, y Kotlin con una distribución de `kotlinc` instalada (solo se probó con los JAR de `lib/`).

