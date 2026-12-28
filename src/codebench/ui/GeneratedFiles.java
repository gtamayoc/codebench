package codebench.ui;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Archivos que genera la ejecución y que el Explorador de OnliCode oculta por defecto: los {@code .class} de Java y
 * de Kotlin, y los {@code .pyc} y las carpetas {@code __pycache__} de Python. Solo se ocultan en el árbol: el disco
 * no se toca, y borrar una carpeta los borra también.
 */
final class GeneratedFiles {

    static final String PYTHON_CACHE = "__pycache__";

    private GeneratedFiles() {
    }

    /** Si el archivo o la carpeta es un generado que el árbol oculta. */
    static boolean matches(Path path, boolean directory) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString().toLowerCase(Locale.ROOT);
        if (directory) {
            return name.equals(PYTHON_CACHE);
        }
        return name.endsWith(".class") || name.endsWith(".pyc");
    }

    /**
     * Cuántos archivos oculta el filtro dentro de {@code path} (que no es un generado): los generados sueltos y todo
     * el contenido de las carpetas {@code __pycache__}.
     */
    static int hiddenFilesIn(Path path) {
        if (!Files.isDirectory(path)) {
            return 0;
        }
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(path)) {
            for (Path child : stream) {
                boolean directory = Files.isDirectory(child);
                if (matches(child, directory)) {
                    count += directory ? filesIn(child) : 1;
                } else if (directory) {
                    count += hiddenFilesIn(child);
                }
            }
        } catch (IOException e) {
            // Una carpeta que no se puede leer no suma: el borrado informará si falla.
        }
        return count;
    }

    private static int filesIn(Path directory) {
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path child : stream) {
                count += Files.isDirectory(child) ? filesIn(child) : 1;
            }
        } catch (IOException e) {
            // Igual que arriba.
        }
        return count;
    }
}
