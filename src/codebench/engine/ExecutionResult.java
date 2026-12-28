package codebench.engine;

/**
 * Resultado de compilar y ejecutar una solución.
 *
 * Tiempos (sección 3.4 del PRD), todos en nanosegundos:
 * - compileNanos: compilación con javax.tools.
 * - runNanos: solo el código del usuario, medido dentro de la JVM con System.nanoTime().
 * - jvmNanos: arranque y cierre del proceso y de la JVM (tiempo total de proceso menos runNanos).
 */
public final class ExecutionResult {

    public enum Status {
        OK,
        COMPILE_ERROR,
        RUNTIME_ERROR,
        TIMEOUT,
        INTERNAL_ERROR
    }

    private static final double NANOS_PER_MILLI = 1_000_000.0;

    private final Status status;
    private final String compileOutput;
    private final String stdout;
    private final String stderr;
    private final int exitCode;
    private final long compileNanos;
    private final long runNanos;
    private final long jvmNanos;
    private final String message;

    private final ExecutionMetrics metrics;

    public ExecutionResult(Status status, String compileOutput, String stdout, String stderr,
                           int exitCode, long compileNanos, long runNanos, long jvmNanos,
                           String message) {
        this(status, compileOutput, stdout, stderr, exitCode, compileNanos, runNanos, jvmNanos,
                message, ExecutionMetrics.NONE);
    }

    public ExecutionResult(Status status, String compileOutput, String stdout, String stderr,
                           int exitCode, long compileNanos, long runNanos, long jvmNanos,
                           String message, ExecutionMetrics metrics) {
        this.status = status;
        this.compileOutput = compileOutput;
        this.stdout = stdout;
        this.stderr = stderr;
        this.exitCode = exitCode;
        this.compileNanos = compileNanos;
        this.runNanos = runNanos;
        this.jvmNanos = jvmNanos;
        this.message = message;
        this.metrics = metrics;
    }

    /** Métricas de memoria y CPU medidas dentro de la JVM; NONE si no se pudieron medir. */
    public ExecutionMetrics getMetrics() {
        return metrics;
    }

    public Status getStatus() {
        return status;
    }

    public String getCompileOutput() {
        return compileOutput;
    }

    public String getStdout() {
        return stdout;
    }

    public String getStderr() {
        return stderr;
    }

    public int getExitCode() {
        return exitCode;
    }

    public long getCompileNanos() {
        return compileNanos;
    }

    public long getRunNanos() {
        return runNanos;
    }

    public long getJvmNanos() {
        return jvmNanos;
    }

    public double getCompileMillis() {
        return compileNanos / NANOS_PER_MILLI;
    }

    public double getRunMillis() {
        return runNanos / NANOS_PER_MILLI;
    }

    public double getJvmMillis() {
        return jvmNanos / NANOS_PER_MILLI;
    }

    /** Mensaje corto para el usuario, por ejemplo "Tiempo agotado". */
    public String getMessage() {
        return message;
    }
}
