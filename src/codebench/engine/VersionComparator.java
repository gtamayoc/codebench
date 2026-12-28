package codebench.engine;

import codebench.i18n.Texts;

import java.util.ArrayList;
import java.util.List;

/**
 * Compara varias implementaciones del mismo problema (sección 3.5 del PRD).
 * Ejecuta cada una varias veces con los mismos casos, en el mismo lenguaje y JDK,
 * y resume tiempo, memoria y aciertos.
 *
 * Tiempo por repetición = suma del tiempo medido dentro de la JVM de cada caso.
 * Memoria por repetición = mayor heap usado al terminar un caso.
 */
public final class VersionComparator {

    /** Una implementación a comparar. */
    public static final class Candidate {
        private final String name;
        private final String code;

        public Candidate(String name, String code) {
            this.name = name;
            this.code = code;
        }

        public String getName() {
            return name;
        }

        public String getCode() {
            return code;
        }
    }

    /** Resultado de una implementación. Si no compila, {@link #isCompiled()} es false. */
    public static final class Row {
        private final String name;
        private final boolean compiled;
        private final String message;
        private final Stats.Summary runtimeMs;
        private final Stats.Summary memoryMb;
        private final int passed;
        private final int total;

        Row(String name, boolean compiled, String message, Stats.Summary runtimeMs,
            Stats.Summary memoryMb, int passed, int total) {
            this.name = name;
            this.compiled = compiled;
            this.message = message;
            this.runtimeMs = runtimeMs;
            this.memoryMb = memoryMb;
            this.passed = passed;
            this.total = total;
        }

        public String getName() {
            return name;
        }

        public boolean isCompiled() {
            return compiled;
        }

        public String getMessage() {
            return message;
        }

        public Stats.Summary getRuntimeMs() {
            return runtimeMs;
        }

        public Stats.Summary getMemoryMb() {
            return memoryMb;
        }

        public int getPassed() {
            return passed;
        }

        public int getTotal() {
            return total;
        }
    }

    private final TestRunner runner;

    public VersionComparator(TestRunner runner) {
        this.runner = runner;
    }

    /** Ejecuta la implementación {@code repetitions} veces y resume los resultados. */
    public Row compare(Candidate candidate, String className, String method, List<TestCase> cases,
                       int repetitions, long timeoutMs, Environment env) {
        List<Double> times = new ArrayList<>();
        List<Double> memories = new ArrayList<>();
        int passed = 0;
        int total = cases.size();

        for (int r = 0; r < repetitions; r++) {
            TestRunReport report = runner.runAll(candidate.getCode(), className, method, cases, timeoutMs, env);
            if (!report.isCompiled()) {
                return new Row(candidate.getName(), false, firstLine(report.getCompileMessages()),
                        Stats.of(times), Stats.of(memories), 0, total);
            }
            double sumMs = 0;
            double maxMb = 0;
            passed = 0;
            for (TestResult t : report.getResults()) {
                if (t.getStatus() == TestResult.Status.PASSED) {
                    passed++;
                }
                sumMs += t.getRunNanos() / 1_000_000.0;
                if (t.getHeapUsedBytes() >= 0) {
                    maxMb = Math.max(maxMb, t.getHeapUsedBytes() / (1024.0 * 1024.0));
                }
            }
            times.add(sumMs);
            memories.add(maxMb);
        }
        return new Row(candidate.getName(), true, "", Stats.of(times), Stats.of(memories), passed, total);
    }

    private static String firstLine(String text) {
        for (String line : text.split("\n")) {
            if (!line.trim().isEmpty()) {
                return line.trim();
            }
        }
        return Texts.get("status.compileError");
    }
}
