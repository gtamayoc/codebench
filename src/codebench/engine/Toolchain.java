package codebench.engine;

import codebench.i18n.Texts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Un JDK instalado: su carpeta, su versión y sus ejecutables. */
public final class Toolchain {

    private static final Pattern VERSION = Pattern.compile("JAVA_VERSION=\"([^\"]+)\"");
    /** "11.0.29" → 11; "1.8.0_351" → 8; "17" → 17. */
    private static final Pattern MAJOR = Pattern.compile("^(?:1\\.)?(\\d+)");

    private final Path home;
    private final String version;

    public Toolchain(Path home, String version) {
        this.home = home;
        this.version = version;
    }

    /** Lee la versión del archivo "release" del JDK; "?" si no se puede leer. */
    static Toolchain of(Path home) {
        String version = "?";
        try {
            String text = new String(Files.readAllBytes(home.resolve("release")), StandardCharsets.UTF_8);
            Matcher m = VERSION.matcher(text);
            if (m.find()) {
                version = m.group(1);
            }
        } catch (IOException ignored) {
            // Sin archivo release (JDK antiguo): se muestra sin versión.
        }
        return new Toolchain(home, version);
    }

    public Path getHome() {
        return home;
    }

    /** Versión mayor del JDK, o 0 si no se conoce. */
    public int getMajorVersion() {
        Matcher m = MAJOR.matcher(version);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    public String getVersion() {
        return version;
    }

    /** Ejecutable para compilar y ejecutar sin ventana de consola (javaw, o java si no existe). */
    public Path javaw() {
        Path w = home.resolve("bin").resolve("javaw.exe");
        return Files.isRegularFile(w) ? w : home.resolve("bin").resolve("java.exe");
    }

    public boolean isValid() {
        return Files.isRegularFile(home.resolve("bin").resolve("javac.exe"))
                && Files.isRegularFile(home.resolve("bin").resolve("java.exe"));
    }

    /** Texto corto para la lista: versión y nombre de la carpeta (la ruta completa va en el tooltip). */
    @Override
    public String toString() {
        Path name = home.getFileName();
        return Texts.format("toolchain.label", version, name == null ? home : name);
    }

    /** Clave para comparar JDK iguales (ruta normalizada). */
    String key() {
        return home.toAbsolutePath().normalize().toString().toLowerCase();
    }
}
