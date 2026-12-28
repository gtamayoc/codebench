package codebench.engine;

/**
 * Métricas medidas dentro de la JVM que ejecuta la solución (sección 3.4 del PRD).
 * Un valor -1 significa "no disponible".
 */
public final class ExecutionMetrics {

    public static final ExecutionMetrics NONE = new ExecutionMetrics(-1, -1, -1, -1, -1, -1);

    private final long elapsedNanos;
    private final long threadCpuNanos;
    private final long processCpuNanos;
    private final long heapUsedBytes;
    private final long heapMaxBytes;
    private final long jvmUsedBytes;

    public ExecutionMetrics(long elapsedNanos, long threadCpuNanos, long processCpuNanos,
                            long heapUsedBytes, long heapMaxBytes, long jvmUsedBytes) {
        this.elapsedNanos = elapsedNanos;
        this.threadCpuNanos = threadCpuNanos;
        this.processCpuNanos = processCpuNanos;
        this.heapUsedBytes = heapUsedBytes;
        this.heapMaxBytes = heapMaxBytes;
        this.jvmUsedBytes = jvmUsedBytes;
    }

    /** Tiempo del método main del usuario (System.nanoTime). */
    public long getElapsedNanos() {
        return elapsedNanos;
    }

    /** CPU consumida por el hilo principal mientras corría el código del usuario. */
    public long getThreadCpuNanos() {
        return threadCpuNanos;
    }

    /** CPU total del proceso hasta el final (incluye el arranque de la JVM). */
    public long getProcessCpuNanos() {
        return processCpuNanos;
    }

    /** Heap usado al terminar el código del usuario. */
    public long getHeapUsedBytes() {
        return heapUsedBytes;
    }

    /** Límite máximo de heap configurado (-Xmx). */
    public long getHeapMaxBytes() {
        return heapMaxBytes;
    }

    /** Memoria de la JVM al terminar: heap usado más memoria no-heap (metaspace, código, etc.). */
    public long getJvmUsedBytes() {
        return jvmUsedBytes;
    }
}
