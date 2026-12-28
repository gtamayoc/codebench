package codebench.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Busca JDK instalados. Orden de prioridad (el primero es el predeterminado):
 * 1. Carpetas "bin" del PATH, en el orden del PATH (regla: lo que hace "javac" en la terminal).
 * 2. JAVA_HOME.
 * 3. Carpetas añadidas a mano (pueden ser un JDK o una carpeta que contiene varios JDK).
 * Solo se listan JDK válidos (con bin\javac.exe y bin\java.exe), sin duplicados.
 */
public final class JdkLocator {

    private JdkLocator() {
    }

    public static List<Toolchain> find(List<Path> extraFolders) {
        Map<String, Toolchain> found = new LinkedHashMap<>();
        for (String entry : System.getenv().getOrDefault("PATH", "").split(";")) {
            if (entry.trim().isEmpty()) {
                continue;
            }
            Path dir = Paths.get(entry.trim());
            if (dir.getFileName() != null && "bin".equalsIgnoreCase(dir.getFileName().toString())) {
                add(found, dir.getParent());
            }
        }
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.trim().isEmpty()) {
            add(found, Paths.get(javaHome.trim()));
        }
        for (Path folder : extraFolders) {
            if (isJdk(folder)) {
                add(found, folder);
            } else if (Files.isDirectory(folder)) {
                try (Stream<Path> children = Files.list(folder)) {
                    children.filter(Files::isDirectory).sorted().forEach(c -> add(found, c));
                } catch (java.io.IOException ignored) {
                    // Carpeta no legible: se omite.
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    /**
     * Primer JDK de la lista que puede ejecutar el compilador de Kotlin (JDK 17 o posterior), o null si no hay ninguno.
     * Se elige con el mismo orden que la lista, así que el usuario no tiene que escogerlo.
     */
    public static Toolchain kotlinCompiler(List<Toolchain> toolchains) {
        for (Toolchain t : toolchains) {
            if (t.isValid() && t.getMajorVersion() >= Environment.KOTLIN_COMPILER_MIN_JDK) {
                return t;
            }
        }
        return null;
    }

    private static void add(Map<String, Toolchain> found, Path home) {
        if (home == null || !isJdk(home)) {
            return;
        }
        Toolchain t = Toolchain.of(home);
        found.putIfAbsent(t.key(), t);
    }

    static boolean isJdk(Path home) {
        return Files.isRegularFile(home.resolve("bin").resolve("javac.exe"))
                && Files.isRegularFile(home.resolve("bin").resolve("java.exe"));
    }
}
