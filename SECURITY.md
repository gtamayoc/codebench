# Política de seguridad

## Versiones compatibles

CodeBench Desktop está en desarrollo temprano. Las correcciones de seguridad se publican solo para la última versión y para la rama `main`.

| Versión | Compatible |
| --- | --- |
| `main` y la última versión publicada | Sí |
| Versiones anteriores | No |

## Cómo reportar una vulnerabilidad

**No abras un issue público** para una vulnerabilidad. Repórtala de forma privada:

1. Abre la pestaña **Security** del repositorio.
2. Pulsa **Report a vulnerability**.
3. Describe el problema, los pasos para reproducirlo, la versión afectada y el impacto que crees que tiene.

También puedes usar el formulario directo: <https://github.com/gtamayoc/codebench/security/advisories/new>.

Mantén la información en privado hasta que publiquemos una corrección. Intentaremos confirmar la recepción del reporte, valorarlo y mantenerte informado. Si lo deseas, citaremos tu nombre o usuario en la nota de la corrección.

## Alcance

**Dentro del alcance:**

- Que CodeBench incumpla los límites que anuncia en [docs/SEGURIDAD.md](docs/SEGURIDAD.md) (tiempo, memoria o carpeta de trabajo de cada ejecución).
- Que la propia aplicación lea o escriba fuera de la carpeta del proyecto o de sus datos (por ejemplo, mediante rutas o enlaces simbólicos).
- Que la descarga de una ficha por URL («Cargar ficha») haga algo que no esté previsto.
- Fallos en el manejo de los datos locales (`workspace\`, `logs\`, historial) que expongan o corrompan información.
- Problemas en el ejecutable `.exe` generado o en los scripts de `tools/`.

**Fuera del alcance:**

- Que el código que escribe la persona usuaria acceda a archivos, red o procesos. CodeBench lo ejecuta con los permisos del usuario de Windows, y así está documentado en [docs/SEGURIDAD.md](docs/SEGURIDAD.md). Es una limitación conocida, no una vulnerabilidad.
- Vulnerabilidades de dependencias de terceros sin una ruta de explotación en CodeBench. Repórtalas también al proyecto afectado.
- Ingeniería social, ataques contra la infraestructura de GitHub o pruebas contra equipos y datos de terceros.

Gracias por ayudar a mantener CodeBench Desktop seguro.
