package codebench.engine;

import java.util.List;

/**
 * Programas auxiliares que se generan para cada ejecución:
 * - Run: llama al main de la solución y escribe las métricas (metrics.txt).
 * - Casos: llama al método con cada entrada, mide la llamada y escribe el resultado (result.txt).
 * Existen en Java y en Kotlin. Solo usan API pública de cada lenguaje.
 */
final class Harness {

    static final String CLASS = "CodeBenchHarness";
    static final String METRICS_FILE = "metrics.txt";
    static final String RESULT_FILE = "result.txt";

    private Harness() {
    }

    static String fileName(Language language) {
        return CLASS + language.getExtension();
    }

    static String runSource(Language language, String className) {
        return language == Language.KOTLIN ? kotlinRun(className) : javaRun(className);
    }

    static String testSource(Language language, String className, String method, List<TestCase> cases) {
        return language == Language.KOTLIN
                ? kotlinTests(className, method, cases)
                : javaTests(className, method, cases);
    }

    private static String javaRun(String className) {
        return "public final class " + CLASS + " {\n"
                + "    public static void main(String[] args) throws Exception {\n"
                + "        java.lang.management.ThreadMXBean threads = java.lang.management.ManagementFactory.getThreadMXBean();\n"
                + "        long cpuStart = threads.getCurrentThreadCpuTime();\n"
                + "        long start = System.nanoTime();\n"
                + "        try {\n"
                + "            " + className + ".main(args);\n"
                + "        } finally {\n"
                + "            long elapsed = System.nanoTime() - start;\n"
                + "            long cpu = threads.getCurrentThreadCpuTime() - cpuStart;\n"
                + "            Runtime rt = Runtime.getRuntime();\n"
                + "            long heapUsed = rt.totalMemory() - rt.freeMemory();\n"
                + "            long jvmUsed = heapUsed + java.lang.management.ManagementFactory.getMemoryMXBean()\n"
                + "                    .getNonHeapMemoryUsage().getUsed();\n"
                + "            long processCpu = ProcessHandle.current().info().totalCpuDuration()\n"
                + "                    .map(d -> d.toNanos()).orElse(-1L);\n"
                + "            String text = \"elapsed=\" + elapsed + \"\\n\" + \"cpu=\" + cpu + \"\\n\"\n"
                + "                    + \"processCpu=\" + processCpu + \"\\n\" + \"heapUsed=\" + heapUsed + \"\\n\"\n"
                + "                    + \"heapMax=\" + rt.maxMemory() + \"\\n\" + \"jvmUsed=\" + jvmUsed + \"\\n\";\n"
                + "            java.nio.file.Files.write(java.nio.file.Paths.get(\"" + METRICS_FILE + "\"),\n"
                + "                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8));\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    private static String kotlinRun(String className) {
        return "object " + CLASS + " {\n"
                + "    @JvmStatic\n"
                + "    fun main(args: Array<String>) {\n"
                + "        val threads = java.lang.management.ManagementFactory.getThreadMXBean()\n"
                + "        val cpuStart = threads.currentThreadCpuTime\n"
                + "        val start = System.nanoTime()\n"
                + "        try {\n"
                + "            Class.forName(\"" + className + "Kt\").getMethod(\"main\", Array<String>::class.java)\n"
                + "                .invoke(null, args)\n"
                + "        } finally {\n"
                + "            val elapsed = System.nanoTime() - start\n"
                + "            val cpu = threads.currentThreadCpuTime - cpuStart\n"
                + "            val rt = Runtime.getRuntime()\n"
                + "            val heapUsed = rt.totalMemory() - rt.freeMemory()\n"
                + "            val jvmUsed = heapUsed + java.lang.management.ManagementFactory.getMemoryMXBean()\n"
                + "                .nonHeapMemoryUsage.used\n"
                + "            val processCpu = ProcessHandle.current().info().totalCpuDuration()\n"
                + "                .map { it.toNanos() }.orElse(-1L)\n"
                + "            val text = \"elapsed=$elapsed\\ncpu=$cpu\\nprocessCpu=$processCpu\\nheapUsed=$heapUsed\\nheapMax=${rt.maxMemory()}\\njvmUsed=$jvmUsed\\n\"\n"
                + "            java.nio.file.Files.write(java.nio.file.Paths.get(\"" + METRICS_FILE + "\"),\n"
                + "                text.toByteArray(Charsets.UTF_8))\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    private static String javaTests(String className, String method, List<TestCase> cases) {
        StringBuilder sb = new StringBuilder();
        sb.append("public final class ").append(CLASS).append(" {\n")
          .append("    static String show(Object o) {\n")
          .append("        if (o == null) return \"null\";\n")
          .append("        if (!o.getClass().isArray()) return String.valueOf(o);\n")
          .append("        StringBuilder b = new StringBuilder(\"[\");\n")
          .append("        int n = java.lang.reflect.Array.getLength(o);\n")
          .append("        for (int i = 0; i < n; i++) {\n")
          .append("            if (i > 0) b.append(\", \");\n")
          .append("            b.append(show(java.lang.reflect.Array.get(o, i)));\n")
          .append("        }\n")
          .append("        return b.append(\"]\").toString();\n")
          .append("    }\n")
          .append("    public static void main(String[] args) throws Exception {\n")
          .append("        int idx = Integer.parseInt(args[0]);\n")
          .append("        String out;\n")
          .append("        long start = System.nanoTime();\n")
          .append("        switch (idx) {\n");
        for (int i = 0; i < cases.size(); i++) {
            if (cases.get(i).data) {
                sb.append("case ").append(i).append(": out = \"\"; break;\n");
                continue;
            }
            sb.append("            case ").append(i).append(": out = show(new ").append(className)
              .append("().").append(method).append('(').append(cases.get(i).getInput())
              .append(")); break;\n");
        }
        sb.append("            default: throw new IllegalArgumentException(\"caso \" + idx);\n")
          .append("        }\n")
          .append("        long elapsed = System.nanoTime() - start;\n")
          .append("        Runtime rt = Runtime.getRuntime();\n")
          .append("        long heap = rt.totalMemory() - rt.freeMemory();\n")
          .append("        java.nio.file.Files.write(java.nio.file.Paths.get(\"").append(RESULT_FILE).append("\"),\n")
          .append("                (elapsed + \"\\n\" + heap + \"\\n\" + out).getBytes(java.nio.charset.StandardCharsets.UTF_8));\n")
          .append("    }\n")
          .append("}\n");
        return sb.toString();
    }

    private static String kotlinTests(String className, String method, List<TestCase> cases) {
        StringBuilder sb = new StringBuilder();
        sb.append("object ").append(CLASS).append(" {\n")
          .append("    fun show(o: Any?): String = when (o) {\n")
          .append("        null -> \"null\"\n")
          .append("        is IntArray -> o.joinToString(\", \", \"[\", \"]\")\n")
          .append("        is LongArray -> o.joinToString(\", \", \"[\", \"]\")\n")
          .append("        is DoubleArray -> o.joinToString(\", \", \"[\", \"]\")\n")
          .append("        is BooleanArray -> o.joinToString(\", \", \"[\", \"]\")\n")
          .append("        is Array<*> -> o.joinToString(\", \", \"[\", \"]\") { show(it) }\n")
          .append("        is Collection<*> -> o.joinToString(\", \", \"[\", \"]\") { show(it) }\n")
          .append("        else -> o.toString()\n")
          .append("    }\n")
          .append("    @JvmStatic\n")
          .append("    fun main(args: Array<String>) {\n")
          .append("        val idx = args[0].toInt()\n")
          .append("        val start = System.nanoTime()\n")
          .append("        val out: String = when (idx) {\n");
        for (int i = 0; i < cases.size(); i++) {
            if (cases.get(i).data) {
                sb.append(i).append(" -> \"\"\n");
                continue;
            }
            sb.append("            ").append(i).append(" -> show(").append(className).append("().")
              .append(method).append('(').append(cases.get(i).getInput()).append("))\n");
        }
        sb.append("            else -> throw IllegalArgumentException(\"caso $idx\")\n")
          .append("        }\n")
          .append("        val elapsed = System.nanoTime() - start\n")
          .append("        val rt = Runtime.getRuntime()\n")
          .append("        val heap = rt.totalMemory() - rt.freeMemory()\n")
          .append("        java.nio.file.Files.write(java.nio.file.Paths.get(\"").append(RESULT_FILE).append("\"),\n")
          .append("            \"$elapsed\\n$heap\\n$out\".toByteArray(Charsets.UTF_8))\n")
          .append("    }\n")
          .append("}\n");
        return sb.toString();
    }
}
