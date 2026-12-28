package codebench.storage;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Registro local de errores (sección 9 del PRD). Escribe en logs\codebench.log.
 * Nunca lanza excepciones: si no puede escribir, no interrumpe la aplicación.
 */
public final class AppLog {

    private static final Path LOG_FILE = Paths.get("logs", "codebench.log");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private AppLog() {
    }

    public static synchronized void error(String message, Throwable t) {
        StringWriter trace = new StringWriter();
        if (t != null) {
            t.printStackTrace(new PrintWriter(trace));
        }
        String line = LocalDateTime.now().format(STAMP) + " ERROR " + message + "\n" + trace;
        try {
            Files.createDirectories(LOG_FILE.getParent());
            Files.write(LOG_FILE, line.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // Sin registro en disco no se puede hacer más: la aplicación sigue funcionando.
        }
    }
}
