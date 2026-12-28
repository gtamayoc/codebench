package codebench;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Carpeta de la instalación (lib\ y ayuda\), separada de la carpeta de datos (cwd).
 * En desarrollo es el cwd, igual que antes. En el .exe portable el lanzador fija
 * la propiedad codebench.app a la carpeta de los archivos de la aplicación.
 */
public final class AppHome {

    private static final Path ROOT = Paths.get(System.getProperty("codebench.app", "."));

    private AppHome() {
    }

    public static Path lib() {
        return ROOT.resolve("lib");
    }

    public static Path ayuda() {
        return ROOT.resolve("ayuda");
    }
}
