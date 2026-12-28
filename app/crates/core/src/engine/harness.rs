//! Programas auxiliares de cada ejecución, idénticos a los de `Harness.java`:
//! uno llama al `main` y escribe las métricas; otro llama al método con la entrada de un caso.

use std::fmt::Write as _;

pub const CLASS: &str = "CodeBenchHarness";
pub const METRICS_FILE: &str = "metrics.txt";
pub const RESULT_FILE: &str = "result.txt";

pub fn run_source(kotlin: bool, class_name: &str) -> String {
    if kotlin {
        format!(
            "object {CLASS} {{\n    @JvmStatic\n    fun main(args: Array<String>) {{\n        val threads = java.lang.management.ManagementFactory.getThreadMXBean()\n        val cpuStart = threads.currentThreadCpuTime\n        val start = System.nanoTime()\n        try {{\n            Class.forName(\"{class_name}Kt\").getMethod(\"main\", Array<String>::class.java)\n                .invoke(null, args)\n        }} finally {{\n            val elapsed = System.nanoTime() - start\n            val cpu = threads.currentThreadCpuTime - cpuStart\n            val rt = Runtime.getRuntime()\n            val heapUsed = rt.totalMemory() - rt.freeMemory()\n            val jvmUsed = heapUsed + java.lang.management.ManagementFactory.getMemoryMXBean()\n                .nonHeapMemoryUsage.used\n            val processCpu = ProcessHandle.current().info().totalCpuDuration()\n                .map {{ it.toNanos() }}.orElse(-1L)\n            val text = \"elapsed=$elapsed\\ncpu=$cpu\\nprocessCpu=$processCpu\\nheapUsed=$heapUsed\\nheapMax=${{rt.maxMemory()}}\\njvmUsed=$jvmUsed\\n\"\n            java.nio.file.Files.write(java.nio.file.Paths.get(\"{METRICS_FILE}\"),\n                text.toByteArray(Charsets.UTF_8))\n        }}\n    }}\n}}\n"
        )
    } else {
        format!(
            "public final class {CLASS} {{\n    public static void main(String[] args) throws Exception {{\n        java.lang.management.ThreadMXBean threads = java.lang.management.ManagementFactory.getThreadMXBean();\n        long cpuStart = threads.getCurrentThreadCpuTime();\n        long start = System.nanoTime();\n        try {{\n            {class_name}.main(args);\n        }} finally {{\n            long elapsed = System.nanoTime() - start;\n            long cpu = threads.getCurrentThreadCpuTime() - cpuStart;\n            Runtime rt = Runtime.getRuntime();\n            long heapUsed = rt.totalMemory() - rt.freeMemory();\n            long jvmUsed = heapUsed + java.lang.management.ManagementFactory.getMemoryMXBean()\n                    .getNonHeapMemoryUsage().getUsed();\n            long processCpu = ProcessHandle.current().info().totalCpuDuration()\n                    .map(d -> d.toNanos()).orElse(-1L);\n            String text = \"elapsed=\" + elapsed + \"\\n\" + \"cpu=\" + cpu + \"\\n\"\n                    + \"processCpu=\" + processCpu + \"\\n\" + \"heapUsed=\" + heapUsed + \"\\n\"\n                    + \"heapMax=\" + rt.maxMemory() + \"\\n\" + \"jvmUsed=\" + jvmUsed + \"\\n\";\n            java.nio.file.Files.write(java.nio.file.Paths.get(\"{METRICS_FILE}\"),\n                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8));\n        }}\n    }}\n}}\n"
        )
    }
}

/// `cases` son las entradas en orden; `None` es un caso tipado, que no se compila como código.
pub fn test_source(kotlin: bool, class_name: &str, method: &str, cases: &[Option<&str>]) -> String {
    if kotlin {
        kotlin_tests(class_name, method, cases)
    } else {
        java_tests(class_name, method, cases)
    }
}

fn java_tests(class_name: &str, method: &str, cases: &[Option<&str>]) -> String {
    let mut out = format!(
        "public final class {CLASS} {{\n    static String show(Object o) {{\n        if (o == null) return \"null\";\n        if (!o.getClass().isArray()) return String.valueOf(o);\n        StringBuilder b = new StringBuilder(\"[\");\n        int n = java.lang.reflect.Array.getLength(o);\n        for (int i = 0; i < n; i++) {{\n            if (i > 0) b.append(\", \");\n            b.append(show(java.lang.reflect.Array.get(o, i)));\n        }}\n        return b.append(\"]\").toString();\n    }}\n    public static void main(String[] args) throws Exception {{\n        int idx = Integer.parseInt(args[0]);\n        String out;\n        long start = System.nanoTime();\n        switch (idx) {{\n"
    );
    for (i, input) in cases.iter().enumerate() {
        // Escribir en un `String` no falla.
        let _ = match input {
            None => writeln!(out, "case {i}: out = \"\"; break;"),
            Some(input) => writeln!(
                out,
                "            case {i}: out = show(new {class_name}().{method}({input})); break;"
            ),
        };
    }
    out + &format!(
        "            default: throw new IllegalArgumentException(\"caso \" + idx);\n        }}\n        long elapsed = System.nanoTime() - start;\n        Runtime rt = Runtime.getRuntime();\n        long heap = rt.totalMemory() - rt.freeMemory();\n        java.nio.file.Files.write(java.nio.file.Paths.get(\"{RESULT_FILE}\"),\n                (elapsed + \"\\n\" + heap + \"\\n\" + out).getBytes(java.nio.charset.StandardCharsets.UTF_8));\n    }}\n}}\n"
    )
}

fn kotlin_tests(class_name: &str, method: &str, cases: &[Option<&str>]) -> String {
    let mut out = format!(
        "object {CLASS} {{\n    fun show(o: Any?): String = when (o) {{\n        null -> \"null\"\n        is IntArray -> o.joinToString(\", \", \"[\", \"]\")\n        is LongArray -> o.joinToString(\", \", \"[\", \"]\")\n        is DoubleArray -> o.joinToString(\", \", \"[\", \"]\")\n        is BooleanArray -> o.joinToString(\", \", \"[\", \"]\")\n        is Array<*> -> o.joinToString(\", \", \"[\", \"]\") {{ show(it) }}\n        is Collection<*> -> o.joinToString(\", \", \"[\", \"]\") {{ show(it) }}\n        else -> o.toString()\n    }}\n    @JvmStatic\n    fun main(args: Array<String>) {{\n        val idx = args[0].toInt()\n        val start = System.nanoTime()\n        val out: String = when (idx) {{\n"
    );
    for (i, input) in cases.iter().enumerate() {
        // Escribir en un `String` no falla.
        let _ = match input {
            None => writeln!(out, "{i} -> \"\""),
            Some(input) => writeln!(
                out,
                "            {i} -> show({class_name}().{method}({input}))"
            ),
        };
    }
    out + &format!(
        "            else -> throw IllegalArgumentException(\"caso $idx\")\n        }}\n        val elapsed = System.nanoTime() - start\n        val rt = Runtime.getRuntime()\n        val heap = rt.totalMemory() - rt.freeMemory()\n        java.nio.file.Files.write(java.nio.file.Paths.get(\"{RESULT_FILE}\"),\n            \"$elapsed\\n$heap\\n$out\".toByteArray(Charsets.UTF_8))\n    }}\n}}\n"
    )
}
