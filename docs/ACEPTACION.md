# Criterios de aceptación

Qué tiene que cumplir `CodeBench.exe` antes de entregarlo y cómo se comprueba.

`app\tools\e2e.ps1` copia el `.exe` solo a una carpeta vacía, lo abre en un escritorio de Windows aparte y maneja la página por el puerto de depuración de WebView2. No usa el ratón ni el teclado de quien lo lanza. Termina con error si falla algún paso.

En una terminal de administrador, WebView2 no funciona en un escritorio aparte: usa una normal, o `-SameDesktop` para abrir la aplicación a la vista. Es lo que hace GitHub.

```powershell
cd app
npm run build:exe
powershell -NoProfile -ExecutionPolicy Bypass -File tools\e2e.ps1
```

## Lo que comprueba el recorrido

| # | Criterio | Cómo se comprueba |
|---|---|---|
| 1 | Se inicia y se cierra | El lanzador abre Leet a 1140×720, o lo que quepa en la pantalla, y al cerrar no quedan procesos. |
| 2 | Escribe y ejecuta código | Una solución correcta aprueba los casos propios, en Java y en Kotlin. «Ejecutar main» muestra tiempo y memoria. |
| 3 | Prueba varias entradas | Cada caso propio queda aprobado o fallido por separado. |
| 4 | Detecta resultados incorrectos | Un esperado cambiado deja ese caso como «Resultado distinto». |
| 5 | Explica los errores | El error de compilación se muestra y se subraya; una excepción queda como error. |
| 6 | Un fallo no bloquea | Un bucle infinito se corta y la siguiente ejecución funciona. |
| 7 | Juez local | «Enviar» pide preparar el juez si falta, crea 145 casos y da «Aceptado», «Respuesta incorrecta» y «Tiempo límite excedido» cuando corresponde. El caso fallido se puede añadir a los propios. |
| 8 | Compara versiones | Dos versiones guardadas se miden y se comparan. |
| 9 | Conserva el trabajo | Al reabrir siguen el código, las versiones, los casos, el juez y los envíos. El historial de SQLite registra ejecuciones y envíos. |
| 10 | OnliCode | Abre un proyecto reciente, ejecuta Java y Python, y guarda y previsualiza una nota. |
| 11 | Avisa de lo que falta | Sin WebView2 aparece un aviso en lugar de cerrarse en silencio. |
| 12 | Sin errores ocultos | La consola de la página no registra ninguno. |

Con `-Workspace <carpeta>` abre además una copia de unos datos anteriores y comprueba que las sesiones conservan su código, sus casos, sus versiones y sus notas.

**Última pasada: 29-12-2026.** 35 comprobaciones sin fallos, con el `.exe` de `main` y `thiserror` 2.0.27 (10,7 MB). Los datos anteriores eran los de `app/crates/core/tests/fixtures/data`, con la interfaz en español y sin su retorno de carro suelto: al editar una sesión, el editor convierte ese carácter en un salto de línea.

## Lo que hay que mirar a mano

El recorrido no lo cubre. Conviene probarlo antes de una entrega con cambios de interfaz:

- Doble clic en `CodeBench.bat` y en el `.exe`.
- El instalador con sus ventanas: idioma, acceso directo del menú Inicio y del escritorio, y desinstalar desde Aplicaciones. Lo demás lo prueba `app\tools\installer-test.ps1`.
- Selectores nativos de carpeta y de archivo.
- Arrastre de divisores y cambio de tamaño de la ventana con el ratón.
- Navegación con Tab y foco visible.
- Fluidez del desplazamiento en una pantalla real (la ventana se pinta sin GPU).
- Cambio de idioma al reiniciar.
- Uso con la red desconectada. La aplicación solo la usa en «Cargar ficha» y al abrir un enlace.
- Kotlin con una distribución de `kotlinc` instalada: el recorrido usa los JAR de `lib/`.
