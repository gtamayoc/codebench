package codebench.engine;

import codebench.i18n.Texts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compila y ejecuta una solución (Java o Kotlin) con el JDK y el lenguaje del entorno.
 * La ejecución va en un proceso aparte (javaw) con límite de tiempo y de heap.
 * Un arnés generado llama al main y mide su tiempo dentro de la JVM.
 *
 * Nota: esto aísla procesos, pero no es un sandbox de seguridad completo (sección 6 del PRD).
 */
public final class CodeRunner {

    public static final long DEFAULT_TIMEOUT_MS = 5_000L;
    static final String HEAP_LIMIT = "-Xmx256m";
    private static final String JAVA_DEFAULT_IMPORTS = "import java.util.*; import java.util.function.*; "
            + "import java.util.stream.*; import java.io.*; import java.math.*; ";
    private static final String HARNESS_HINT = Texts.get("engine.harnessHint");
            

    private final Path runsRoot;

    public CodeRunner(Path runsRoot) {
        this.runsRoot = runsRoot;
    }

    public static CodeRunner defaultRunner() {
        return new CodeRunner(Paths.get("runs"));
    }

    /** Texto que se compila. En Java se añaden imports en la línea 1, sin desplazar los números de línea. */
    public static String prepare(String source, Language language) {
        return language == Language.JAVA ? JAVA_DEFAULT_IMPORTS + source : source;
    }

    /** Mensaje si el código declara un paquete (no se admite), o cadena vacía. */
    static String packageError(String source) {
        return source.stripLeading().startsWith("package ")
                ? Texts.get("engine.package") + "\n"
                : "";
    }

    /** Si el error viene del arnés, añade una pista; si no, devuelve el texto tal cual. */
    static String withHarnessHint(String messages) {
        return messages.contains(Harness.CLASS + ".") ? messages + HARNESS_HINT : messages;
    }

    /**
     * Compila {@code source} como {@code className} en el lenguaje del entorno y lo ejecuta.
     * No lanza excepciones: los fallos se devuelven en el resultado.
     */
    public ExecutionResult run(String source, String className, long timeoutMs, Environment env) {
        String problem = packageError(source);
        if (problem.isEmpty()) {
            problem = env.missingPiece();
        }
        if (!problem.isEmpty()) {
            return new ExecutionResult(ExecutionResult.Status.COMPILE_ERROR, problem, "", "",
                    -1, 0, 0, 0, Texts.get("status.compileError"));
        }
        Path dir = null;
        try {
            Files.createDirectories(runsRoot);
            // Ruta absoluta: el proceso hijo arranca dentro de esta carpeta.
            dir = Files.createTempDirectory(runsRoot.toAbsolutePath(), "exec-");
            Language language = env.getLanguage();
            Path src = dir.resolve(className + language.getExtension());
            Path harness = dir.resolve(Harness.fileName(language));
            Files.write(src, prepare(source, language).getBytes(StandardCharsets.UTF_8));
            Files.write(harness, Harness.runSource(language, className).getBytes(StandardCharsets.UTF_8));

            long compileStart = System.nanoTime();
            Compiler.Result compiled = Compiler.compile(env, dir, Arrays.asList(src, harness));
            long compileNanos = System.nanoTime() - compileStart;
            if (!compiled.success) {
                return new ExecutionResult(ExecutionResult.Status.COMPILE_ERROR,
                        withHarnessHint(compiled.messages), "", "", -1, compileNanos, 0, 0, Texts.get("status.compileError"));
            }
            return execute(env, dir, timeoutMs, compileNanos, compiled.messages);
        } catch (IOException | RuntimeException e) {
            return new ExecutionResult(ExecutionResult.Status.INTERNAL_ERROR, "", "", "",
                    -1, 0, 0, 0, Texts.format("error.internal", e.getMessage()));
        } finally {
            ProcessRunner.deleteRecursively(dir);
        }
    }

    private ExecutionResult execute(Environment env, Path dir, long timeoutMs, long compileNanos,
                                    String compileMessages) throws IOException {
        List<String> cmd = new ArrayList<>(Arrays.asList(env.getToolchain().javaw().toString(), HEAP_LIMIT));
        cmd.addAll(ProcessRunner.UTF8_OUTPUT);
        cmd.addAll(Arrays.asList("-cp", env.runClasspath(dir), Harness.CLASS));
        ProcessRunner.Output out = ProcessRunner.run(cmd, dir, timeoutMs);
        if (out.timedOut) {
            return new ExecutionResult(ExecutionResult.Status.TIMEOUT, compileMessages, out.stdout, out.stderr,
                    -1, compileNanos, out.nanos, 0, Texts.format("engine.timeout", timeoutMs));
        }
        ExecutionMetrics metrics = readMetrics(dir.resolve(Harness.METRICS_FILE));
        long inside = metrics.getElapsedNanos();
        long runNanos = inside >= 0 ? inside : out.nanos;
        long jvmNanos = inside >= 0 ? Math.max(0, out.nanos - inside) : 0;
        String note = inside >= 0 ? "" : Texts.get("engine.totalTime");
        if (out.exitCode != 0) {
            return new ExecutionResult(ExecutionResult.Status.RUNTIME_ERROR, compileMessages, out.stdout, out.stderr,
                    out.exitCode, compileNanos, runNanos, jvmNanos,
                    Texts.format("engine.runtimeError", out.exitCode, note), metrics);
        }
        return new ExecutionResult(ExecutionResult.Status.OK, compileMessages, out.stdout, out.stderr,
                0, compileNanos, runNanos, jvmNanos, Texts.format("engine.ok", note), metrics);
    }

    /** Lee metrics.txt (clave=valor). Si falta o está incompleto, devuelve valores -1. */
    static ExecutionMetrics readMetrics(Path file) {
        if (!Files.isRegularFile(file)) {
            return ExecutionMetrics.NONE;
        }
        Map<String, Long> values = new LinkedHashMap<>();
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    values.put(line.substring(0, eq).trim(), Long.parseLong(line.substring(eq + 1).trim()));
                }
            }
        } catch (IOException | NumberFormatException e) {
            return ExecutionMetrics.NONE;
        }
        if (!values.containsKey("elapsed")) {
            return ExecutionMetrics.NONE;
        }
        return new ExecutionMetrics(
                values.getOrDefault("elapsed", -1L),
                values.getOrDefault("cpu", -1L),
                values.getOrDefault("processCpu", -1L),
                values.getOrDefault("heapUsed", -1L),
                values.getOrDefault("heapMax", -1L),
                values.getOrDefault("jvmUsed", -1L));
    }
}
