# Seguridad y aislamiento

CodeBench ejecuta código escrito por el usuario. Ese código puede ser cualquier cosa, así que este documento dice con claridad qué protege la aplicación y qué no.

## Lo que hace la aplicación

- **Un proceso independiente por ejecución.** Cada compilación y cada ejecución corren en un proceso `javaw` aparte. Si el programa falla o se cuelga, la ventana sigue respondiendo.
- **Tiempo máximo.** Cada ejecución tiene un límite de 5 segundos (`CodeRunner.DEFAULT_TIMEOUT_MS`). La compilación tiene un límite de 60 segundos. Al pasarlo, el proceso se termina a la fuerza (`destroyForcibly`).
- **Memoria limitada.** Las ejecuciones de la solución usan `-Xmx256m`. La compilación de Kotlin usa `-Xmx512m`. Esto limita el heap de la JVM; no limita la memoria que pide el código fuera del heap.
- **La interfaz no se bloquea.** Compilar, ejecutar y comparar se hacen en segundo plano (`SwingWorker`). Mientras tanto la ventana responde y el botón Ejecutar queda deshabilitado.
- **Archivos temporales separados.** Cada ejecución tiene su propia carpeta dentro de `runs\`. Al terminar, la carpeta se borra (`ProcessRunner.deleteRecursively`).
- **Sin ejecución de archivos externos.** La aplicación no ejecuta scripts ni archivos del disco que el usuario no haya escrito en el editor. Solo ejecuta los compiladores y el arnés de la propia aplicación.
- **Red solo por acción del usuario.** La aplicación no se conecta al arrancar ni en segundo plano. Hay dos caminos: «Cargar ficha» descarga la página de una URL `https` que el usuario escribe (`ProblemFiles.fetchAsync`; 10 s para conectar y 20 s para la respuesta); las URL de leetcode.com no se descargan, solo rellenan el origen del borrador. «Abrir original» y los enlaces de las notas abren el navegador del sistema (`Desktop.browse`). Las pruebas usan solo `127.0.0.1`.
- **Datos locales.** Sesiones, historial y registros se guardan en `workspace\` y `logs\`. La ventana Privacidad (desde Ajustes) explica qué se guarda y dónde.

## Lo que NO hace la aplicación

**Ejecutar en un proceso aparte no es un sandbox de seguridad.** El código del usuario corre con los mismos permisos que el usuario de Windows. Puede, en principio:

- leer y escribir archivos del disco;
- abrir conexiones de red, salvo la descarga de una ficha que el usuario pide con «Cargar ficha» (ver «Red solo por acción del usuario»);
- ejecutar otros programas;
- consumir CPU y disco sin límite (solo se limita el tiempo y el heap).

La aplicación no impide ninguna de estas acciones.

**Los casos de prueba se interpolan en código fuente generado.** El motor (`Harness.java`) construye un programa auxiliar que llama al método del usuario con la entrada de cada caso. Esa entrada se inserta literalmente en el código fuente Java o Kotlin que se compila y ejecuta. Esto es por diseño: la entrada debe ser una expresión válida del lenguaje (por ejemplo `new int[]{3, 5, 7}`), y el usuario ya tiene ejecución de código irrestricta a través del editor, así que en los casos que escribe él mismo la interpolación no amplía la superficie de ataque.

**Una ficha ajena puede traer código.** Un ejemplo que no es un dato tipado es una expresión, y se compila al ejecutar los casos. La versión Rust no acepta esas fichas desde un enlace; al abrirlas desde un archivo, enseña el código y pide confirmación.

## Recomendaciones de uso

- Ejecute solo código que entienda o que haya escrito usted.
- Abra solo fichas de personas en las que confíe.
- Revise el código antes de pegar soluciones ajenas, sobre todo si incluye llamadas a archivos, red o `Runtime.exec`.
- No deje CodeBench abierto con datos sensibles en el editor si comparte el equipo: el código se guarda en `workspace\`.
- Para un aislamiento real (cuentas separadas, contenedores o máquinas virtuales) use una herramienta de ese tipo; esta aplicación no la sustituye.

## Qué se guarda y dónde

| Ruta | Contenido | Se puede borrar |
|---|---|---|
| `workspace\sessions\` | Código, casos y versiones de cada sesión | Sí, desde la lista de sesiones o a mano con la aplicación cerrada |
| `workspace\history.db` | Historial de ejecuciones (SQLite) | Sí, con la aplicación cerrada |
| `workspace\config.json` | Idioma y carpetas de JDK añadidas | Sí; vuelve a los valores por defecto |
| `logs\codebench.log` | Errores internos para diagnóstico | Sí |
| `runs\` | Carpetas temporales de ejecución | Sí; normalmente quedan vacías |

Ninguno de estos datos sale del equipo.
