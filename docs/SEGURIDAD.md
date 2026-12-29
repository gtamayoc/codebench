# Seguridad y aislamiento

CodeBench ejecuta código escrito por el usuario. Ese código puede ser cualquier cosa, así que este documento dice con claridad qué protege la aplicación y qué no.

## Lo que hace la aplicación

- **Un proceso independiente por ejecución.** Cada compilación y cada ejecución corren en un proceso aparte, y no en el de la ventana. Si el programa falla o se cuelga, la ventana sigue respondiendo. Un envío de Leet prueba todos los casos juez en un mismo proceso.
- **Nada queda en marcha.** Cada proceso va en un Job Object de Windows. Al detenerlo, al agotar el tiempo o al cerrar CodeBench, terminan él y todos los que haya abierto.
- **Tiempo máximo.**

  | Qué | Límite |
  |---|---|
  | Compilar | 60 segundos |
  | Un caso propio o «Ejecutar main» (Leet) | 5 segundos |
  | Un caso juez (Leet) | 2 segundos; se cambia entre 0,5 y 15 en «Preparar juez» |
  | Un caso con la solución de referencia (Leet) | 10 segundos |
  | Un archivo de OnliCode | 30 segundos |

- **Memoria limitada en Leet.** Las soluciones usan `-Xmx256m` y el compilador de Kotlin, `-Xmx512m`. Esto limita el heap de la JVM; no limita la memoria que se pide fuera de él. **OnliCode no limita la memoria.**
- **Archivos temporales separados.** Cada ejecución de Leet tiene su propia carpeta dentro de `workspace\runs\`, que se borra al terminar. OnliCode ejecuta en la carpeta del proyecto: los `.class` que genera Java quedan en ella.
- **OnliCode no sale del proyecto al leer.** Abrir un enlace del explorador que lleva fuera de la carpeta del proyecto es un error, y borrar un enlace borra solo el enlace. Esto limita al editor, no al código que se ejecuta.
- **Red solo por acción del usuario.** La aplicación no se conecta al arrancar ni en segundo plano. «Cargar ficha» descarga la página de una URL `https` que el usuario escribe: sin redirecciones, 4 MB como máximo, 10 segundos para conectar y 20 en total. Las URL de leetcode.com no se descargan, solo rellenan el origen del borrador. «Abrir original» y los enlaces de las notas abren el navegador del sistema.
- **Datos locales.** Sesiones, historial y registros se guardan en `workspace\` y `logs\`. La ventana Privacidad (desde Ajustes) explica qué se guarda y dónde.

## Lo que NO hace la aplicación

**Ejecutar en un proceso aparte no es un sandbox de seguridad.** El código del usuario corre con los mismos permisos que el usuario de Windows. Puede, en principio:

- leer y escribir archivos del disco;
- abrir conexiones de red;
- ejecutar otros programas;
- consumir CPU y disco sin más límite que el tiempo.

La aplicación no impide ninguna de estas acciones.

**Una entrada escrita como expresión es código.** Un caso con «Datos tipados», que necesita la firma del problema, son datos: se comprueban con sus tipos y no se compilan. En los demás, la entrada es una expresión del lenguaje (por ejemplo `new int[]{3, 5, 7}`) y se inserta tal cual en el programa que se compila y ejecuta. Es así por diseño: quien escribe sus propios casos ya puede ejecutar cualquier código desde el editor.

**Una ficha ajena puede traer código.** Un ejemplo que no es un dato tipado es una expresión, y se compila al ejecutar los casos. La aplicación no acepta esas fichas desde un enlace; al abrirlas desde un archivo, enseña el código y pide confirmación.

## Recomendaciones de uso

- Ejecute solo código que entienda o que haya escrito usted.
- Abra solo fichas y proyectos de personas en las que confíe.
- Revise el código antes de pegar soluciones ajenas, sobre todo si incluye llamadas a archivos, red o `Runtime.exec`.
- No deje CodeBench abierto con datos sensibles en el editor si comparte el equipo: el código se guarda en `workspace\`.
- Para un aislamiento real (cuentas separadas, contenedores o máquinas virtuales) use una herramienta de ese tipo; esta aplicación no la sustituye.

## Qué se guarda y dónde

Las carpetas están junto al `.exe`. Si esa carpeta es de solo lectura, en `%LOCALAPPDATA%\CodeBench\data`.

| Ruta | Contenido | Se puede borrar |
|---|---|---|
| `workspace\sessions\` | Código, casos y versiones de cada sesión | Sí, desde la lista de sesiones o a mano con la aplicación cerrada |
| `workspace\judge\` | Casos juez de cada problema, con su solución de referencia | Sí, con la aplicación cerrada; hay que volver a crearlos para enviar |
| `workspace\submissions\` | Los 50 últimos envíos de cada problema, con su código | Sí, con la aplicación cerrada |
| `workspace\onlicode-projects\` | Proyectos creados con «Nuevo proyecto» | Solo si no los necesita: es su código |
| `workspace\history.db` | Historial de ejecuciones (SQLite) | Sí, con la aplicación cerrada |
| `workspace\config.json` | Idioma, editor y carpetas de JDK añadidas | Sí; vuelve a los valores por defecto |
| `workspace\state.json`, `workspace\onlicode-state.json` | Última sesión, proyectos recientes y paneles | Sí, con la aplicación cerrada |
| `workspace\webview\` | Caché de la ventana (WebView2) | Sí, con la aplicación cerrada |
| `workspace\runs\` | Carpetas temporales de ejecución | Sí; normalmente quedan vacías |
| `logs\codebench.log` | Errores internos para diagnóstico | Sí |

Si un archivo de datos está dañado, la aplicación no lo sustituye sin guardar antes una copia al lado, con `.corrupt` en el nombre.

Ninguno de estos datos sale del equipo.
