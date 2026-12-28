# Línea base: portable Java frente al .exe de Rust (US-002)

Medición del 2026-12-22 con el portable Java recién generado (JDK 17) y el `.exe` de Rust **vacío** (commit `cf767fb`,
una ventana sin interfaz). Las cifras de Rust son su punto de partida: crecerán al portar funciones.

## Cómo repetirla

Desde `app/`, con un portable Java ya generado y `npm run build:exe` hecho:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools\measure.ps1 -Java <portable Java>
```

`export\java\CodeBench.exe` sirve como portable si está al día (`CodeBench.bat export java`). El detalle de cada ejecución queda
en `app\target\measure\resultados.json`.

- Cada ejecución corre en un escritorio de Windows aparte, dentro de un Job Object que cuenta todos sus procesos.
- Cifras: mediana de 5 ejecuciones. La memoria se toma tras 10 s en reposo y suma todos los procesos.
- La medición usa su propio perfil de WebView2 y sus propios datos, y devuelve los runtimes Java que ya estaban en
  `%LOCALAPPDATA%\CodeBench\runtime`.

Entorno de medición: Windows 10 de 64 bits, WebView2 159, JDK 17. Las cifras dependen del equipo; compare siempre Java y Rust en la misma máquina.

## Tamaño y arranque

| | Java | Rust |
| --- | --- | --- |
| `.exe` | 98,3 MB | 3,0 MB |
| En disco además del `.exe` | 117 MB de runtime extraído | 8 MB de perfil de WebView2 |
| Primer arranque: ventana visible | 4,06 s | 0,04 s (contenido cargado: 0,51 s) |
| Arranques siguientes: ventana visible | 0,74 s | 0,04 s (contenido cargado: 0,45 s) |

La ventana de Rust aparece antes de que WebView2 pinte; lo comparable con Java es el «contenido cargado».

## Memoria en reposo

| | Procesos | Privada (MB) | Comprometida (MB) | Conjunto de trabajo (MB) |
| --- | --- | --- | --- | --- |
| Java, lanzador | 2 | 64 | 354 | 101 |
| Java, ventana de Leet | 2 | 67 | 181 | 108 |
| Rust vacío | 7 | **104** | 163 | 341 |
| Rust vacío con `--disable-gpu` | 7 | **61** | 100 | 292 |

- **Privada** (conjunto de trabajo privado) es la columna «Memoria» del Administrador de tareas. Es la cifra que se
  usa para comparar.
- **Comprometida** es la memoria reservada a la app, esté o no en RAM.
- **Conjunto de trabajo** cuenta varias veces las páginas compartidas entre procesos: con 7 procesos exagera.

Reparto de Rust sin opciones (privada, MB): GPU 51, proceso principal 29, página 13, red 6, almacenamiento 3,
informes de fallos 2. Con `--disable-gpu` el proceso de GPU baja de 51 a 8.

`--in-process-gpu` se probó y apenas cambia nada (98 MB privados).

La fila de `--disable-gpu` sale de una ejecución aparte, solo de Rust:
`tools\measure.ps1 -BrowserArgs "--disable-gpu"`. La app **no** lleva esa opción puesta.

## Límites de estas cifras

- Se mide en un escritorio que no se muestra. En el escritorio visible el proceso de GPU puede gastar distinto.
- Con poca RAM libre, Windows puede recortar el conjunto de trabajo y bajar las cifras privadas.
- Se comparan estados distintos: Rust vacío contra Java con su interfaz completa.
- `--disable-gpu` pinta por CPU. No se ha medido su efecto en la fluidez: hay que comprobarlo con el editor (US-015).

## Conclusión

- Peso y arranque: la migración cumple de sobra (objetivos: 15 MB o menos y menos de 1 s con la ventana vacía).
- Memoria: **tal como está, no cumple**. Rust vacío usa 40 MB más que Java en la cifra del Administrador de tareas.
  Con `--disable-gpu` queda 3-6 MB por debajo, un margen que la interfaz probablemente consumirá (estimación, no
  medida). En memoria comprometida, Rust ya está por debajo.

## Cifras finales (US-025)

Medición del 2026-12-23 del `.exe` completo contra un portable Java generado ese mismo día (mismo equipo y método).
La app de Rust lleva `--disable-gpu`.

| | Java | Rust | Objetivo | ¿Cumple? |
| --- | --- | --- | --- | --- |
| `.exe` | 98,3 MB | 5,3 MB | 15 MB o menos | Sí |
| Runtime extraído además del `.exe` | 117 MB | ninguno | sin extracción | Sí |
| Primer arranque: ventana visible | 4,26 s | 0,04 s (contenido cargado: 0,54 s) | menos de 1 s | Sí |
| Arranques siguientes: ventana visible | 0,74 s | 0,05 s (contenido cargado: 0,45 s) | menos de 1 s | Sí |
| Memoria privada, lanzador | **63 MB** | **67 MB** | menor que Java | **No**, 4 MB más |
| Memoria privada, Leet abierto | **67 MB** | **73 MB** | menor que Java | **No**, 6 MB más |
| Memoria comprometida, lanzador / Leet | 353 / 183 MB | 108 / 112 MB | | Menor |
| Procesos | 2 | 7 | | |

En memoria privada las dos quedan casi a la par y varían unos MB entre tandas (otra tanda del mismo día dio 65 MB a
las dos en el lanzador). Lo que no se puede decir es que Rust use menos en la cifra del Administrador de tareas.

### Sin GPU

Probado antes de aplicarlo, con el mismo `.exe` y la opción puesta desde fuera:

| | Con GPU | `--disable-gpu` |
| --- | --- | --- |
| Privada, lanzador | 116 MB | 65 MB |
| Privada, Leet abierto | 125 MB | 75 MB |
| Comprometida, Leet abierto | 185 MB | 114 MB |
| Pulsación en la línea 2.500 de 5.000: mediana / p95 / máximo | 3,7-3,9 / 4,8-5,2 / 7,0-8,3 ms | 3,5-3,8 / 5,0-5,1 / 7,6-8,0 ms |

El criterio era aplicarlo solo si ahorraba memoria y cada pulsación seguía por debajo de 16 ms. Con la opción ya
dentro del `.exe`: mediana 4,4 ms, p95 6,2 ms, máximo 11,1 ms y ningún fotograma perdido.

La opción está en `BROWSER_ARGS` (`app/src-tauri/src/main.rs`). Para volver a comparar con GPU hay que quitarla y
recompilar. La fluidez del desplazamiento en una pantalla visible no se ha medido.
