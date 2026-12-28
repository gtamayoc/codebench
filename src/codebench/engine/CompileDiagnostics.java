package codebench.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extrae de la salida del compilador los errores del archivo del usuario, con su línea.
 *
 * Solo cuenta errores (no advertencias) y solo del archivo de la solución: los errores del arnés
 * de ejecución no se muestran en el editor. Java y Kotlin escriben el error de forma distinta:
 * <pre>
 * Solution.java:5: error: ';' expected
 * e: /ruta/Solution.kt:3:5 Unresolved reference: foo
 * </pre>
 */
public final class CompileDiagnostics {

    private CompileDiagnostics() {
    }

    /**
     * Devuelve línea (empezando en 1) → mensajes de error de esa línea, separados por salto de línea.
     * {@code fileName} es el nombre del archivo de la solución, por ejemplo {@code Solution.java}.
     */
    public static Map<Integer, String> errorsFor(String compilerOutput, String fileName) {
        if (compilerOutput == null || compilerOutput.isEmpty()) {
            return Collections.emptyMap();
        }
        String name = Pattern.quote(fileName);
        // Formato de javac y de kotlinc actual: "Solution.kt:3:22: error: mensaje".
        Pattern withError = Pattern.compile("^(?:.*[\\\\/])?" + name + ":(\\d+)(?::\\d+)?: error: (.*)$");
        // Formato antiguo de kotlinc: "e: /ruta/Solution.kt:3:5 mensaje".
        Pattern oldKotlin = Pattern.compile("^e: (?:file:///)?(?:.*[\\\\/])?" + name + ":(\\d+)(?::\\d+)?\\s+(.*)$");

        Map<Integer, String> errors = new LinkedHashMap<>();
        for (String raw : compilerOutput.split("\r?\n")) {
            String line = raw.trim();
            Matcher m = withError.matcher(line);
            if (!m.matches()) {
                m = oldKotlin.matcher(line);
                if (!m.matches()) {
                    continue;
                }
            }
            int number = Integer.parseInt(m.group(1));
            String message = m.group(2).trim();
            String previous = errors.get(number);
            errors.put(number, previous == null ? message : previous + "\n" + message);
        }
        return errors;
    }
}
