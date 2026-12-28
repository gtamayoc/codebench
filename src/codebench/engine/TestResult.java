package codebench.engine;

import codebench.i18n.Texts;

/** Resultado de un caso de prueba. El tiempo mide solo la llamada al método, dentro de la JVM. */
public final class TestResult {

    public enum Status {
        PASSED(Texts.get("tag.passed"), Texts.get("result.passed")),
        FAILED(Texts.get("tag.failed"), Texts.get("result.failed")),
        ERROR(Texts.get("tag.error"), Texts.get("result.error")),
        TIMEOUT(Texts.get("tag.timeout"), Texts.get("result.timeout"));

        private final String tag;
        private final String label;

        Status(String tag, String label) {
            this.tag = tag;
            this.label = label;
        }

        public String getTag() {
            return tag;
        }

        public String getLabel() {
            return label;
        }
    }

    private final int index;
    private final Status status;
    private final String actual;
    private final long runNanos;
    private final long heapUsedBytes;
    private final String message;

    public TestResult(int index, Status status, String actual, long runNanos, String message) {
        this(index, status, actual, runNanos, -1, message);
    }

    /** @param heapUsedBytes heap usado al terminar la llamada al método, o -1 si no se midió */
    public TestResult(int index, Status status, String actual, long runNanos, long heapUsedBytes, String message) {
        this.index = index;
        this.status = status;
        this.actual = actual;
        this.runNanos = runNanos;
        this.heapUsedBytes = heapUsedBytes;
        this.message = message;
    }

    public long getHeapUsedBytes() {
        return heapUsedBytes;
    }

    public int getIndex() {
        return index;
    }

    public Status getStatus() {
        return status;
    }

    public String getActual() {
        return actual;
    }

    public long getRunNanos() {
        return runNanos;
    }

    public String getMessage() {
        return message;
    }
}
