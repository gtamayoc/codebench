package codebench.storage;

import codebench.i18n.Texts;

import codebench.engine.TestCase;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sesión de trabajo ("hoja"): un problema con su código, casos de prueba y versiones guardadas.
 */
public final class Session {

    /** Versión guardada de la solución: una foto del código en un momento dado. */
    public static final class Version {
        private final String name;
        private final long savedAt;
        private final String code;

        public Version(String name, long savedAt, String code) {
            this.name = name;
            this.savedAt = savedAt;
            this.code = code;
        }

        public String getName() {
            return name;
        }

        public long getSavedAt() {
            return savedAt;
        }

        public String getCode() {
            return code;
        }
    }

    private final String id;
    private final long createdAt;
    private String name;
    private String method;
    private String code;
    private long updatedAt;
    private final List<TestCase> cases = new ArrayList<>();
    private final List<Version> versions = new ArrayList<>();
    private String language = "JAVA";
    private String jdkHome;
    public String statement = "";
    public String constraints = "";
    public String origin = "";
    public String notes = "";
    public codebench.engine.ProblemSignature signature;

    public static Session blank(String name) {
        long now = System.currentTimeMillis();
        return new Session(newId(), name, "", "", now, now);
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language == null ? "JAVA" : language;
    }

    /** Carpeta del JDK elegido para esta sesión, o null para usar el predeterminado. */
    public String getJdkHome() {
        return jdkHome;
    }

    public void setJdkHome(String jdkHome) {
        this.jdkHome = jdkHome;
    }

    public Session(String id, String name, String method, String code, long createdAt, long updatedAt) {
        this.id = id;
        this.name = name;
        this.method = method;
        this.code = code;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /** Código de ejemplo de una sesión nueva. La clase debe llamarse Solution. */
    public static final String SAMPLE_CODE =
            "// Solución de ejemplo. La clase debe llamarse Solution.\n"
            + "// Run ejecuta main; Run All llama al método de la tabla de casos.\n"
            + "import java.util.*;\n"
            + "public class Solution {\n"
            + "    public boolean canMakeArithmeticProgression(int[] arr) {\n"
            + "        Arrays.sort(arr);\n"
            + "        for (int i = 2; i < arr.length; i++) {\n"
            + "            if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false;\n"
            + "        }\n"
            + "        return true;\n"
            + "    }\n"
            + "\n"
            + "    public static void main(String[] args) {\n"
            + "        System.out.println(new Solution().canMakeArithmeticProgression(new int[]{3, 5, 7, 9}));\n"
            + "        System.err.println(\"Aviso de prueba por stderr\");\n"
            + "    }\n"
            + "}\n";

    /** Ejemplo de código de Kotlin. El archivo se llama Solution.kt; main está en SolutionKt. */
    public static final String SAMPLE_KOTLIN =
            "// Solución de ejemplo en Kotlin. La clase debe llamarse Solution.\n"
            + "class Solution {\n"
            + "    fun canMakeArithmeticProgression(arr: IntArray): Boolean {\n"
            + "        arr.sort()\n"
            + "        for (i in 2 until arr.size) {\n"
            + "            if (arr[i] - arr[i - 1] != arr[1] - arr[0]) return false\n"
            + "        }\n"
            + "        return true\n"
            + "    }\n"
            + "}\n"
            + "\n"
            + "fun main(args: Array<String>) {\n"
            + "    println(Solution().canMakeArithmeticProgression(intArrayOf(3, 5, 7, 9)))\n"
            + "    System.err.println(\"Aviso de prueba por stderr\")\n"
            + "}\n";

    /** Ejemplo de inicio para cada lenguaje. */
    public static String sampleFor(String language) {
        return "KOTLIN".equals(language) ? SAMPLE_KOTLIN : SAMPLE_CODE;
    }

    /** Casos por defecto del problema en cada lenguaje (la entrada usa la sintaxis del lenguaje). */
    public static List<TestCase> defaultCases(String language) {
        List<TestCase> list = new ArrayList<>();
        if ("KOTLIN".equals(language)) {
            list.add(new TestCase(Texts.get("case.progression"), "intArrayOf(3, 5, 7, 9)", "true"));
            list.add(new TestCase(Texts.get("case.none"), "intArrayOf(1, 2, 4, 8)", "false"));
            list.add(new TestCase(Texts.get("case.equal"), "intArrayOf(5, 5, 5, 5)", "true"));
            list.add(new TestCase(Texts.get("case.descending"), "intArrayOf(20, 15, 10, 5)", "true"));
        } else {
            list.add(new TestCase(Texts.get("case.progression"), "new int[]{3, 5, 7, 9}", "true"));
            list.add(new TestCase(Texts.get("case.none"), "new int[]{1, 2, 4, 8}", "false"));
            list.add(new TestCase(Texts.get("case.equal"), "new int[]{5, 5, 5, 5}", "true"));
            list.add(new TestCase(Texts.get("case.descending"), "new int[]{20, 15, 10, 5}", "true"));
        }
        return list;
    }

    /** Sesión nueva con el ejemplo y los cuatro casos del PRD. Aún no está guardada. */
    public static Session createNew(String name, long now) {
        Session s = new Session(newId(), name, "canMakeArithmeticProgression", SAMPLE_CODE, now, now);
        s.getCases().add(new TestCase(Texts.get("case.progression"), "new int[]{3, 5, 7, 9}", "true"));
        s.getCases().add(new TestCase(Texts.get("case.none"), "new int[]{1, 2, 4, 8}", "false"));
        s.getCases().add(new TestCase(Texts.get("case.equal"), "new int[]{5, 5, 5, 5}", "true"));
        s.getCases().add(new TestCase(Texts.get("case.descending"), "new int[]{20, 15, 10, 5}", "true"));
        return s;
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void touch(long now) {
        this.updatedAt = now;
    }

    public List<TestCase> getCases() {
        return cases;
    }

    public List<Version> getVersions() {
        return versions;
    }
}
