package codebench.engine;

import codebench.i18n.Texts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ejecuta los casos de prueba con el lenguaje y el JDK del entorno.
 * Compila la solución y un arnés que llama al método con cada entrada.
 * Cada caso corre en su propio proceso: un caso que falla o se cuelga no afecta a los demás.
 */
public final class TestRunner {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");

    private final Path runsRoot;

    public TestRunner(Path runsRoot) {
        this.runsRoot = runsRoot;
    }

    public static TestRunner defaultRunner() {
        return new TestRunner(Paths.get("runs"));
    }

    /** Recibe el avance de los casos, desde el hilo que ejecuta {@link #runAll}. */
    public interface Progress {
        void started(int index);

        void finished(TestResult result);
    }

    /** Compila y ejecuta todos los casos. No lanza excepciones: los fallos van en el informe. */
    public TestRunReport runAll(String source, String className, String methodName,
                                List<TestCase> cases, long timeoutMs, Environment env) {
        return runAll(source, className, methodName, cases, timeoutMs, env, null);
    }

    /**
     * Igual que la anterior, avisando de cada caso a {@code progress} (puede ser null).
     * Si se interrumpe el hilo, termina el caso en curso y no empieza los siguientes.
     */
    public TestRunReport runAll(String source, String className, String methodName, List<TestCase> cases,
                                long timeoutMs, Environment env, Progress progress) {
        String problem = CodeRunner.packageError(source);
        if (problem.isEmpty() && !IDENTIFIER.matcher(methodName).matches()) {
            problem = Texts.format("engine.invalidMethod", methodName) + "\n";
        }
        if (problem.isEmpty() && cases.isEmpty()) {
            problem = Texts.get("engine.noCases") + "\n";
        }
        if (problem.isEmpty()) {
            problem = env.missingPiece();
        }
        if (!problem.isEmpty()) {
            return TestRunReport.failed(problem);
        }

        Path dir = null;
        try {
            for (TestCase c : cases) if (c.data) TypedData.validate(c);
            Files.createDirectories(runsRoot);
            dir = Files.createTempDirectory(runsRoot.toAbsolutePath(), "tests-");
            Language language = env.getLanguage();
            Path src = dir.resolve(className + language.getExtension());
            Path harness = dir.resolve(Harness.fileName(language));
            Files.write(src, (CodeRunner.prepare(source, language) + nodeSources(source, cases, language))
                    .getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < cases.size(); i++) {
                TestCase c = cases.get(i);
                if (c.data) {
                    java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
                    data.put("class", className);
                    data.put("method", methodName);
                    data.put("signature", c.signature.toMap());
                    data.put("arguments", TypedData.arguments(c));
                    Files.writeString(dir.resolve("case-" + i + ".json"), codebench.storage.Json.write(data));
                }
            }
            Files.write(harness, Harness.testSource(language, className, methodName, cases)
                    .getBytes(StandardCharsets.UTF_8));

            Compiler.Result compiled = Compiler.compile(env, dir, Arrays.asList(src, harness));
            if (!compiled.success) {
                return TestRunReport.failed(CodeRunner.withHarnessHint(compiled.messages));
            }
            List<TestResult> results = new ArrayList<>();
            for (int i = 0; i < cases.size() && !Thread.currentThread().isInterrupted(); i++) {
                if (progress != null) {
                    progress.started(i);
                }
                TestResult result = runCase(env, dir, i, cases.get(i), timeoutMs);
                results.add(result);
                if (progress != null) {
                    progress.finished(result);
                }
            }
            return new TestRunReport(true, compiled.messages, results);
        } catch (IOException | RuntimeException e) {
            return TestRunReport.failed(Texts.format("error.internal", e.getMessage()) + "\n");
        } finally {
            ProcessRunner.deleteRecursively(dir);
        }
    }

    private static TestResult runCase(Environment env, Path dir, int index, TestCase testCase,
                                      long timeoutMs) throws IOException {
        Path resultFile = dir.resolve(Harness.RESULT_FILE);
        Files.deleteIfExists(resultFile);
        List<String> cmd = Arrays.asList(env.getToolchain().javaw().toString(), CodeRunner.HEAP_LIMIT,
                "-cp", env.runClasspath(dir), Harness.CLASS, String.valueOf(index));
        if (testCase.data) {
            String runtimePath;
            try {
                runtimePath = Paths.get(TypedRuntime.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            } catch (java.net.URISyntaxException ex) {
                throw new IOException(ex);
            }
            cmd = Arrays.asList(env.getToolchain().javaw().toString(), CodeRunner.HEAP_LIMIT,
                    "-cp", env.runClasspath(dir) + java.io.File.pathSeparator + runtimePath,
                    TypedRuntime.class.getName(), "case-" + index + ".json");
        }
        ProcessRunner.Output out = ProcessRunner.run(cmd, dir, timeoutMs);

        if (out.timedOut) {
            return new TestResult(index, TestResult.Status.TIMEOUT, "", 0, Texts.format("engine.timeout", timeoutMs));
        }
        if (out.exitCode != 0) {
            return new TestResult(index, TestResult.Status.ERROR, "", 0, firstLine(out.stderr));
        }
        if (!Files.exists(resultFile)) {
            return new TestResult(index, TestResult.Status.ERROR, "", 0, Texts.get("engine.noResult"));
        }
        try {
            List<String> lines = Files.readAllLines(resultFile, StandardCharsets.UTF_8);
            long nanos = Long.parseLong(lines.get(0).trim());
            long heap = Long.parseLong(lines.get(1).trim());
            String actual = String.join("\n", lines.subList(2, lines.size())).trim();
            boolean same = actual.equals(testCase.getExpected().trim());
            if (testCase.data && testCase.hasExpected) {
                same = TypedData.equal(codebench.storage.Json.parse(actual),
                        codebench.storage.Json.parse(testCase.getExpected()), testCase.signature.resultType());
            }
            if (!testCase.hasExpected) same = false;
            return new TestResult(index, same ? TestResult.Status.PASSED : TestResult.Status.FAILED,
                    actual, nanos, heap, "");
        } catch (RuntimeException e) {
            return new TestResult(index, TestResult.Status.ERROR, "", 0, Texts.get("engine.unreadable"));
        }
    }

    private static String firstLine(String text) {
        for (String line : text.split("\n")) {
            if (!line.trim().isEmpty()) {
                return line.trim();
            }
        }
        return Texts.get("engine.unknownError");
    }

    private static String nodeSources(String source, List<TestCase> cases, Language language) {
        StringBuilder result = new StringBuilder();
        for (String node : Arrays.asList("ListNode", "TreeNode")) {
            boolean required = cases.stream().anyMatch(c -> c.data && c.signature != null
                    && (c.signature.types.contains(node) || c.signature.returns.equals(node)));
            if (!required || Pattern.compile("\\bclass\\s+" + node + "\\b").matcher(source).find()) continue;
            if (language == Language.JAVA) {
                result.append("\nclass ").append(node).append(" { public int val; public ")
                        .append(node).append(node.equals("ListNode") ? " next;" : " left, right;")
                        .append(" public ").append(node).append("(int val) { this.val = val; } }\n");
            } else {
                result.append("\nclass ").append(node).append("(@JvmField var `val`: Int) {\n");
                for (String member : node.equals("ListNode") ? Arrays.asList("next") : Arrays.asList("left", "right"))
                    result.append("@JvmField var ").append(member).append(": ").append(node).append("? = null\n");
                result.append("}\n");
            }
        }
        return result.toString();
    }
}
