# CodeBench Sans

Familia original para la interfaz de CodeBench. Los trazos editables están en `glyphs.txt`, con la línea base en 0 y la altura de las mayúsculas en 70. Cada línea contiene una letra y sus trazos. M mueve el punto inicial, L dibuja una recta, Q y C trazan curvas, Z cierra el contorno y D coloca un punto. El ancho de trazo de cada peso y las marcas diacríticas se editan en `build.py`.

Para regenerar Regular y Bold se necesita Python 3.10 o superior con fontTools (probado con 4.68.0) y JDK 11 o superior en el PATH. Desde la raíz del repositorio ejecutar `python tools/typeface/build.py`. Los dos TTF y la licencia para distribución están en `assets/fonts`. La aplicación usa los TTF ya generados.

La licencia SIL Open Font License 1.1 se aplica a la familia y sus fuentes de diseño.
