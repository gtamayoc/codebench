package codebench.engine;

import java.util.Collections;
import java.util.List;

/** Resultado de ejecutar todos los casos: compilación y, si compila, un resultado por caso. */
public final class TestRunReport {

    private final boolean compiled;
    private final String compileMessages;
    private final List<TestResult> results;

    public TestRunReport(boolean compiled, String compileMessages, List<TestResult> results) {
        this.compiled = compiled;
        this.compileMessages = compileMessages;
        this.results = results;
    }

    /** Informe de un fallo antes de ejecutar casos (compilación, nombre de método, etc.). */
    public static TestRunReport failed(String message) {
        return new TestRunReport(false, message, Collections.<TestResult>emptyList());
    }

    public boolean isCompiled() {
        return compiled;
    }

    public String getCompileMessages() {
        return compileMessages;
    }

    public List<TestResult> getResults() {
        return results;
    }
}
