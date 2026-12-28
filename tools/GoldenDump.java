import codebench.engine.CaseGenerator;
import codebench.engine.CodeRunner;
import codebench.engine.CompileDiagnostics;
import codebench.engine.Language;
import codebench.engine.ProblemSignature;
import codebench.engine.Stats;
import codebench.engine.TestCase;
import codebench.engine.TestRunner;
import codebench.engine.TypedData;
import codebench.engine.VersionComparator;
import codebench.help.HelpBook;
import codebench.help.HelpSearch;
import codebench.i18n.Texts;
import codebench.notes.Markdown;
import codebench.notes.MarkdownFormat;
import codebench.notes.MarkdownSpans;
import codebench.notes.NoteStats;
import codebench.storage.Config;
import codebench.storage.History;
import codebench.storage.Json;
import codebench.storage.OnliCodeState;
import codebench.storage.ProblemFiles;
import codebench.storage.Session;
import codebench.storage.SessionStore;
import codebench.ui.ComparisonDialog;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Escribe las salidas de referencia de la app Java con las que se comprueba la versión Rust (US-003 de
 * tasks/prd-rust-migration.md). Usa las clases reales de src/; las que no son públicas, por reflexión.
 *
 * Uso (desde una carpeta desechable, porque los errores de lectura que se provocan quedan en logs/):
 *   java -Djava.awt.headless=true -cp "&lt;clases&gt;;&lt;repo&gt;/lib/*" GoldenDump &lt;raíz del repositorio&gt;
 *
 * La salida no depende del equipo ni del momento: ids y fechas son fijos. Ejecutarlo dos veces da los mismos bytes.
 */
public final class GoldenDump {

    private static Path root;
    private static Path fixtures;

    public static void main(String[] args) throws Exception {
        root = Paths.get(args[0]).toAbsolutePath().normalize();
        fixtures = root.resolve("app/crates/core/tests/fixtures");
        Files.createDirectories(fixtures);
        Texts.setLanguage("es");

        translations();
        format();
        random();
        generator();
        harness();
        diagnostics();
        stats();
        typed();
        markdown();
        help();
        data();
        compatibility();
        onlicode();
        history();
        problems();
        System.out.println("Fixtures escritos en " + fixtures);
    }

    // ---------------------------------------------------------------- traducciones

    /** es.json y en.json: las plantillas de Messages con el escapado de MessageFormat ya resuelto. */
    private static void translations() throws Exception {
        for (String[] language : new String[][]{{"es", "codebench.i18n.Messages"}, {"en", "codebench.i18n.Messages_en"}}) {
            Object[][] contents = (Object[][]) call(Class.forName(language[1]), newInstance(language[1]), "getContents");
            Map<String, Object> texts = new LinkedHashMap<>();
            Object[] placeholders = new Object[10];
            for (int i = 0; i < placeholders.length; i++) {
                placeholders[i] = "{" + i + "}";
            }
            for (Object[] pair : contents) {
                String key = (String) pair[0];
                String value = (String) pair[1];
                // Solo los textos con marcadores pasan por MessageFormat en la app (con Texts.format).
                if (value.contains("{0")) {
                    value = new MessageFormat(value, Locale.ROOT).format(placeholders);
                }
                if (texts.put(key, value) != null) {
                    throw new IllegalStateException("Clave repetida: " + key);
                }
            }
            write(root.resolve("app/i18n/" + language[0] + ".json"), Json.write(texts));
        }
    }

    /** Texts.format con los tipos de argumento que usa la app: los números salen con separador de millares. */
    private static void format() throws IOException {
        List<Object> out = new ArrayList<>();
        Object[][] samples = {
                {"engine.timeout", 5000L},
                {"engine.timeout", 30000L},
                {"engine.timeout", 999L},
                {"engine.runtimeError", -1073741510, ""},
                {"engine.runtimeError", 1, " · x"},
                {"engine.ok", ""},
                {"onlicode.finished", 1234567L},
                {"compare.progress", "v{1}", 1, 3},
                {"tests.passed", 1000, 1200},
                {"engine.invalidMethod", "a'b {0}"},
                {"gen.caseName", "Aleatorio", "1234567", "1000"},
        };
        for (String language : new String[]{"es", "en"}) {
            Texts.setLanguage(language);
            for (Object[] sample : samples) {
                List<Object> arguments = new ArrayList<>(Arrays.asList(sample).subList(1, sample.length));
                out.add(map("language", language, "key", sample[0], "args", integers(arguments),
                        "result", Texts.format((String) sample[0], arguments.toArray())));
            }
        }
        Texts.setLanguage("es");
        json("format.json", out);
    }

    private static List<Object> integers(List<Object> values) {
        return values.stream().map(v -> v instanceof Integer ? (Object) ((Integer) v).longValue() : v)
                .collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- generador

    /** Secuencias de java.util.Random, para reimplementarlo. Los double van además como bits exactos. */
    private static void random() throws IOException {
        long[] seeds = {0, 1, 42, -1, 123456789012345L, Long.MAX_VALUE, Long.MIN_VALUE};
        int[] bounds = {1, 2, 6, 16, 1000, 1_000_000, 1 << 30, (1 << 30) + 1, Integer.MAX_VALUE};
        List<Object> out = new ArrayList<>();
        for (long seed : seeds) {
            Random rng = new Random(seed);
            List<Object> steps = new ArrayList<>();
            for (int round = 0; round < 4; round++) {
                for (int bound : bounds) {
                    steps.add(map("op", "nextInt", "bound", (long) bound, "value", (long) rng.nextInt(bound)));
                }
                steps.add(map("op", "nextBoolean", "value", rng.nextBoolean()));
                double d = rng.nextDouble();
                steps.add(map("op", "nextDouble", "value", d, "bits", Double.doubleToLongBits(d)));
            }
            out.add(map("seed", seed, "steps", steps));
        }
        json("random.json", out);
    }

    private static void generator() throws IOException {
        List<Object> revisions = new ArrayList<>();
        for (String code : new String[]{"", "class Solution {}", "// ñ á 😀\r\nclass Solution {}\n"}) {
            revisions.add(map("code", code, "revision", CaseGenerator.revisionOf(code)));
        }

        List<Object> validations = new ArrayList<>();
        int max = 1_000_000_000;
        int[][] limits = {
                {6, 2, 20, -1_000_000, 1_000_000}, {1, 1, 1, 0, 0}, {50, 1000, 1000, -max, max},
                {0, 1, 2, 0, 1}, {51, 1, 2, 0, 1}, {1, 0, 2, 0, 1}, {1, 1, 1001, 0, 1}, {1, 3, 2, 0, 1},
                {1, 1, 2, -max - 1, 1}, {1, 1, 2, 0, max + 1}, {1, 1, 2, 5, 4},
                // Math.abs(MIN_VALUE) sigue siendo negativo: Java lo da por válido aunque pasa del límite.
                {1, 1, 2, Integer.MIN_VALUE, 0},
        };
        for (int[] l : limits) {
            validations.add(map("count", (long) l[0], "minSize", (long) l[1], "maxSize", (long) l[2],
                    "minValue", (long) l[3], "maxValue", (long) l[4], "kinds", names(EnumSet.allOf(CaseGenerator.Kind.class)),
                    "error", CaseGenerator.validate(l[0], l[1], l[2], l[3], l[4], EnumSet.allOf(CaseGenerator.Kind.class))));
        }
        validations.add(map("count", 1L, "minSize", 1L, "maxSize", 2L, "minValue", 0L, "maxValue", 1L,
                "kinds", new ArrayList<>(),
                "error", CaseGenerator.validate(1, 1, 2, 0, 1, EnumSet.noneOf(CaseGenerator.Kind.class))));

        ProblemSignature array = signature(Arrays.asList("nums", "target"), Arrays.asList("int[]", "int"), "int[]", -1);
        ProblemSignature scalar = signature(Arrays.asList("n"), Arrays.asList("int"), "boolean", -1);
        ProblemSignature two = signature(Arrays.asList("a", "b"), Arrays.asList("int[]", "int[]"), "void", 0);
        ProblemSignature text = signature(Arrays.asList("s"), Arrays.asList("String"), "int", -1);
        ProblemSignature none = signature(new ArrayList<>(), new ArrayList<>(), "int", -1);
        List<Object> supported = new ArrayList<>();
        for (ProblemSignature s : Arrays.asList(array, scalar, two, text, none, null)) {
            supported.add(map("signature", s == null ? null : s.toMap(), "error", CaseGenerator.unsupported(s)));
        }

        List<Object> runs = new ArrayList<>();
        EnumSet<CaseGenerator.Kind> all = EnumSet.allOf(CaseGenerator.Kind.class);
        runs.add(generate("es", 1, 12, 2, 8, -20, 20, all, array));
        runs.add(generate("es", 42, 6, 2, 20, -1_000_000, 1_000_000, all, array));
        runs.add(generate("es", -7, 8, 1, 6, -max, max, all, two));
        runs.add(generate("es", Long.MAX_VALUE, 5, 1, 1, 0, 0, all, array));
        runs.add(generate("es", 0, 6, 1, 1, -5, 5, all, scalar));
        runs.add(generate("es", 99, 4, 3, 9, 1, 50, all, array));
        runs.add(generate("es", 99, 4, 3, 9, -50, -1, all, array));
        for (CaseGenerator.Kind kind : all) {
            runs.add(generate("es", 2026, 3, 2, 10, -100, 100, EnumSet.of(kind), array));
        }
        runs.add(generate("es", 5, 1, 300, 300, -max, max, EnumSet.of(CaseGenerator.Kind.RANDOM), array));
        runs.add(generate("en", 1, 6, 2, 8, -20, 20, all, array));
        Texts.setLanguage("es");

        json("generator.json", map("revisions", revisions, "validations", validations, "supported", supported,
                "runs", runs));
    }

    private static Map<String, Object> generate(String language, long seed, int count, int minSize, int maxSize,
                                                int minValue, int maxValue, EnumSet<CaseGenerator.Kind> kinds,
                                                ProblemSignature signature) {
        Texts.setLanguage(language);
        String reference = "Referencia";
        String code = "class Solution { }\n";
        CaseGenerator.Settings settings = new CaseGenerator.Settings(seed, count, minSize, maxSize, minValue,
                maxValue, kinds);
        List<Object> cases = new ArrayList<>();
        for (TestCase c : CaseGenerator.generate(settings, signature, reference, code)) {
            cases.add(map("name", c.getName(), "input", c.getInput(), "expected", c.getExpected(),
                    "data", c.data, "hasExpected", c.hasExpected, "provenance", c.provenance));
        }
        return map("language", language, "seed", seed, "count", (long) count, "minSize", (long) minSize,
                "maxSize", (long) maxSize, "minValue", (long) minValue, "maxValue", (long) maxValue,
                "kinds", names(kinds), "signature", signature.toMap(), "referenceName", reference,
                "referenceCode", code, "cases", cases);
    }

    private static List<Object> names(EnumSet<CaseGenerator.Kind> kinds) {
        return kinds.stream().map(k -> (Object) k.name()).collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- harness

    private static void harness() throws Exception {
        Class<?> harness = Class.forName("codebench.engine.Harness");
        ProblemSignature nodes = signature(Arrays.asList("head", "root"), Arrays.asList("ListNode", "TreeNode"),
                "ListNode", -1);
        ProblemSignature ints = signature(Arrays.asList("nums"), Arrays.asList("int[]"), "int", -1);

        List<Object> out = new ArrayList<>();
        for (Language language : Language.values()) {
            boolean kotlin = language == Language.KOTLIN;
            List<TestCase> plain = new ArrayList<>();
            plain.add(testCase("uno", kotlin ? "intArrayOf(3, 5)" : "new int[]{3, 5}", "true", null));
            plain.add(testCase("dos", "\"ñ 😀\", 2", "x", null));
            plain.add(testCase("vacío", "", "", null));
            List<TestCase> mixed = new ArrayList<>(plain);
            mixed.add(1, testCase("datos", "nums = [1,2]", "3", ints));
            List<TestCase> withNodes = new ArrayList<>();
            withNodes.add(testCase("nodos", "head = [1], root = [1,null,2]", "[1]", nodes));

            out.add(map("language", language.name(),
                    "fileName", call(harness, null, "fileName", language),
                    "runSource", call(harness, null, "runSource", language, "Solution"),
                    "tests", Arrays.asList(
                            tests(harness, language, "solve", plain),
                            tests(harness, language, "solve", mixed),
                            tests(harness, language, "merge", withNodes))));
        }

        List<Object> sources = new ArrayList<>();
        for (String source : new String[]{
                "class Solution {}\n", "package x;\nclass Solution {}", "  \n\tpackage x;", "// package x\nclass A {}",
                "packages();", "\u2003package x;", "\u00a0package x;"}) {
            Method packageError = method(CodeRunner.class, "packageError", 1);
            sources.add(map("source", source,
                    "preparedJava", CodeRunner.prepare(source, Language.JAVA),
                    "preparedKotlin", CodeRunner.prepare(source, Language.KOTLIN),
                    "packageError", packageError.invoke(null, source)));
        }
        List<Object> hints = new ArrayList<>();
        Method hint = method(CodeRunner.class, "withHarnessHint", 1);
        for (String messages : new String[]{"Solution.java:1: error: x\n", "CodeBenchHarness.java:3: error: x\n"}) {
            hints.add(map("messages", messages, "result", hint.invoke(null, messages)));
        }
        json("harness.json", map("languages", out, "sources", sources, "hints", hints));
    }

    private static Map<String, Object> tests(Class<?> harness, Language language, String methodName,
                                             List<TestCase> cases) throws Exception {
        List<Object> input = new ArrayList<>();
        List<Object> caseFiles = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            TestCase c = cases.get(i);
            input.add(map("input", c.getInput(), "expected", c.getExpected(), "data", c.data,
                    "signature", c.signature == null ? null : c.signature.toMap()));
            if (c.data) {
                // El mismo archivo que escribe TestRunner para el ayudante Java.
                caseFiles.add(map("index", (long) i, "content", Json.write(map("class", "Solution",
                        "method", methodName, "signature", c.signature.toMap(), "arguments", TypedData.arguments(c)))));
            }
        }
        Method nodeSources = method(TestRunner.class, "nodeSources", 3);
        return map("method", methodName, "cases", input,
                "source", call(harness, null, "testSource", language, "Solution", methodName, cases),
                "nodeSources", nodeSources.invoke(null, "class Solution {}", cases, language),
                "nodeSourcesWithOwnListNode", nodeSources.invoke(null, "class ListNode {}", cases, language),
                "caseFiles", caseFiles);
    }

    private static TestCase testCase(String name, String input, String expected, ProblemSignature signature) {
        TestCase c = new TestCase(name, input, expected);
        c.id = "caso-" + name;
        c.data = signature != null;
        c.signature = signature;
        return c;
    }

    private static ProblemSignature signature(List<String> names, List<String> types, String returns, int observed) {
        ProblemSignature s = new ProblemSignature();
        s.names.addAll(names);
        s.types.addAll(types);
        s.returns = returns;
        s.observedArgument = observed;
        return s;
    }

    // ---------------------------------------------------------------- diagnósticos y estadísticas

    private static void diagnostics() throws IOException {
        String[][] samples = {
                {"", "Solution.java"},
                {"Solution.java:5: error: ';' expected\n        int x\n             ^\n1 error\n", "Solution.java"},
                {"Solution.java:5: error: uno\nSolution.java:5: error: dos\nSolution.java:9: warning: aviso\n"
                        + "CodeBenchHarness.java:3: error: del arnés\nMySolution.java:1: error: otro archivo\n",
                        "Solution.java"},
                {"C:\\Ejemplo Ñandú\\runs\\exec-1\\Solution.java:12: error: cannot find symbol\r\n", "Solution.java"},
                {"Solution.kt:3:22: error: unresolved reference: foo\nSolution.kt:4:1: warning: unused\n", "Solution.kt"},
                {"e: /tmp/x/Solution.kt:3:5 Unresolved reference: a\ne: file:///C:/x y/Solution.kt:8:1 Expecting '}'\n"
                        + "w: /tmp/x/Solution.kt:2:1 aviso\n", "Solution.kt"},
                {"   Solution.java:7: error:   espacios   \n", "Solution.java"},
                {"Solution.java:2: error: \n", "Solution.java"},
                {"Solution.java:3: error: a\u2028b\n", "Solution.java"},
                {"Solution.java:١: error: dígito no ASCII\n", "Solution.java"},
                {"SolutionXjava:1: error: el punto es literal\n", "Solution.java"},
        };
        List<Object> out = new ArrayList<>();
        for (String[] sample : samples) {
            List<Object> errors = new ArrayList<>();
            CompileDiagnostics.errorsFor(sample[0], sample[1]).forEach((line, message) ->
                    errors.add(map("line", (long) line, "message", message)));
            out.add(map("output", sample[0], "fileName", sample[1], "errors", errors));
        }
        json("diagnostics.json", out);
    }

    private static void stats() throws Exception {
        double[][] series = {
                {}, {5}, {2, 1}, {3, 1, 2}, {4, 4, 4, 4}, {10.5, 0.25, 7, 7, 100}, {1e9, 1e9 + 1, 1e9 + 2},
                {0.1, 0.2, 0.3},
        };
        List<Object> summaries = new ArrayList<>();
        for (double[] values : series) {
            summaries.add(map("values", Arrays.stream(values).boxed().collect(Collectors.toList()),
                    "summary", summary(Stats.of(Arrays.stream(values).boxed().collect(Collectors.toList())))));
        }

        // String.format redondea «mitad hacia arriba» sobre la escritura decimal del double.
        List<Object> formats = new ArrayList<>();
        for (double value : new double[]{0, 1.0005, 1.005, 2.675, 0.125, 0.0005, 12345.6789, -1.005, Double.NaN}) {
            formats.add(map("value", number(value),
                    "ms", call(ComparisonDialog.class, null, "ms", value),
                    "mb", call(ComparisonDialog.class, null, "mb", value)));
        }

        double[][][] comparisons = {
                {{10, 5}, {12, 3}},
                {{10, 5}, {10, 5.04}},
                {{10, 5}, {9, 5.06}},
                {{10, 5}},
                {{10, 5}, null, {8, 9}},
                {null, null},
        };
        List<Object> verdicts = new ArrayList<>();
        Constructor<?> row = VersionComparator.Row.class.getDeclaredConstructors()[0];
        row.setAccessible(true);
        Method method = method(ComparisonDialog.class, "verdicts", 1);
        for (double[][] comparison : comparisons) {
            List<Object> rows = new ArrayList<>();
            List<Object> input = new ArrayList<>();
            for (int i = 0; i < comparison.length; i++) {
                double[] r = comparison[i];
                Stats.Summary time = Stats.of(r == null ? new ArrayList<>() : Arrays.asList(r[0]));
                Stats.Summary memory = Stats.of(r == null ? new ArrayList<>() : Arrays.asList(r[1]));
                rows.add(row.newInstance("v" + i, r != null, "", time, memory, 0, 0));
                input.add(r == null ? null : map("medianMs", r[0], "medianMb", r[1]));
            }
            verdicts.add(map("rows", input, "verdicts", method.invoke(null, rows)));
        }
        json("stats.json", map("summaries", summaries, "formats", formats, "verdicts", verdicts));
    }

    private static Map<String, Object> summary(Stats.Summary s) {
        return map("median", number(s.getMedian()), "min", number(s.getMin()), "max", number(s.getMax()),
                "stddev", number(s.getStddev()));
    }

    /** NaN no existe en JSON: va como null. */
    private static Object number(double value) {
        return Double.isNaN(value) ? null : value;
    }

    // ---------------------------------------------------------------- datos tipados

    private static void typed() throws IOException {
        List<Object> arguments = new ArrayList<>();
        ProblemSignature two = signature(Arrays.asList("nums", "target"), Arrays.asList("int[]", "int"), "int[]", -1);
        ProblemSignature kinds = signature(Arrays.asList("s", "flag", "words", "head", "root"),
                Arrays.asList("String", "boolean", "String[]", "ListNode", "TreeNode"), "boolean", -1);
        for (String input : new String[]{
                "nums = [2,7,11,15], target = 9", "target=9,nums=[]", " nums = [ 1 , 2 ] , target = -3 ",
                "nums = [1.0], target = 1e3", "nums = [01], target = 1", "nums = [1.5], target = 1",
                "nums = [2147483648], target = 1", "nums = [1], target = \"1\"", "nums = [1]", "nums = [1], otro = 2",
                "nums = [1], nums = [2], target = 1", "= 1", "nums [1]", "", "nums = [1,], target = 1",
                "nums = [1] target = 1"}) {
            arguments.add(argumentsOf(input, two));
        }
        for (String input : new String[]{
                "s = \"a, b]\\\"\", flag = true, words = [\"x\",\"y,z\"], head = [1,2], root = [1,null,2,3]",
                "s = \"\", flag = false, words = [], head = [], root = [null]",
                "s = \"a\", flag = false, words = [], head = [null], root = []",
                "s = \"a\", flag = false, words = [], head = [], root = [null,1]",
                "s = \"a\", flag = 1, words = [], head = [], root = []"}) {
            arguments.add(argumentsOf(input, kinds));
        }

        String[][] comparisons = {
                {"1", "1", "int"}, {"1", "2", "int"}, {"1.0", "1", "int"}, {"[1,2]", "[ 1 , 2 ]", "int[]"},
                {"[1,2]", "[2,1]", "int[]"}, {"\"a\"", "\"a\"", "String"}, {"true", "false", "boolean"},
                {"[1,null,2,null,null]", "[1,null,2]", "TreeNode"}, {"[1,2]", "[1,2,null]", "TreeNode"},
                {"[]", "[null]", "TreeNode"}, {"1", "\"1\"", "int"},
        };
        List<Object> equal = new ArrayList<>();
        for (String[] c : comparisons) {
            Object result;
            try {
                result = TypedData.equal(Json.parse(c[0]), Json.parse(c[1]), c[2]);
            } catch (RuntimeException e) {
                result = null;
            }
            equal.add(map("actual", c[0], "expected", c[1], "type", c[2], "equal", result));
        }

        // Sin datos tipados, TestRunner compara el texto con String.trim, que solo quita hasta U+0020.
        List<Object> trims = new ArrayList<>();
        for (String text : new String[]{"  a \n", "\u0001a\u001f", "\u00a0a\u00a0", "\u2003a", "a\r\n"}) {
            trims.add(map("text", text, "trimmed", text.trim()));
        }

        List<Object> signatures = new ArrayList<>();
        List<ProblemSignature> samples = Arrays.asList(two, kinds,
                signature(Arrays.asList("a"), Arrays.asList("int[]"), "void", 0),
                signature(Arrays.asList("a"), Arrays.asList("int"), "void", -1),
                signature(Arrays.asList("a"), Arrays.asList("int"), "void", 0),
                signature(Arrays.asList("a"), Arrays.asList("int"), "int", 1),
                signature(Arrays.asList("a", "a"), Arrays.asList("int", "int"), "int", -1),
                signature(Arrays.asList("1a"), Arrays.asList("int"), "int", -1),
                signature(Arrays.asList("ñ"), Arrays.asList("int"), "int", -1),
                signature(Arrays.asList("a"), Arrays.asList("long"), "int", -1),
                signature(Arrays.asList("a"), Arrays.asList("void"), "int", -1),
                signature(Arrays.asList("a"), new ArrayList<>(), "int", -1));
        for (ProblemSignature s : samples) {
            String error = null;
            try {
                s.validate();
            } catch (IllegalArgumentException e) {
                error = e.getMessage();
            }
            signatures.add(map("signature", s.toMap(), "error", error));
        }

        List<Object> parsed = new ArrayList<>();
        for (String text : new String[]{
                "null", " [1,-2,3.5,1e3,1E-2,\"a\\u00f1\\/\\b\\f\"] ", "{\"b\":1,\"a\":{},\"b\":2,\"c\":[]}",
                "\"\u007f\u2028😀\\ud83d\\ude00\\u0001\"", "9223372036854775807", "-0", "-0.0", "1.0", "1e10",
                "100000000.5", "0.00001", "\u2003[1]\u2003", "\u00a0[1]", "[1,]", "{,}", "tru", "1 2", "+1", ".5",
                "9223372036854775808", "\"abc", "\"\\x\""}) {
            String written = null;
            try {
                written = Json.write(Json.parse(text));
            } catch (RuntimeException e) {
                // Rechazado: written queda en null.
            }
            parsed.add(map("text", text, "written", written));
        }
        json("typed.json", map("arguments", arguments, "equal", equal, "trim", trims, "signatures", signatures,
                "json", parsed));
    }

    private static Map<String, Object> argumentsOf(String input, ProblemSignature signature) {
        TestCase c = testCase("x", input, "", signature);
        String values = null;
        String error = null;
        try {
            values = Json.write(TypedData.arguments(c));
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
        List<Object> fields = new ArrayList<>();
        TypedData.fieldsOf(input).forEach((name, value) -> fields.add(map("name", name, "value", value)));
        Map<String, String> ordered = TypedData.fieldsOf(input);
        return map("signature", signature.toMap(), "input", input, "arguments", values, "error", error,
                "fields", fields, "inputOfFields", TypedData.inputOf(ordered));
    }

    // ---------------------------------------------------------------- Markdown

    private static void markdown() throws IOException {
        String[] notes = {
                "", "   \n\n", "# Título\n## Dos\n###### Seis\n####### Siete\n#sin espacio\n#\n",
                "Un párrafo\ncon dos líneas.\n\nOtro.\r\nCon CRLF\r\n",
                "---\n  ----  \n--\n- - -\n",
                "```java\nif (a < b && c > \"d\") {}\n\n```\ntexto\n```\nsin cierre <b>",
                "> cita\n> - [ ] tarea\n> > anidada **negrita**\n>sin espacio\nfuera",
                "> > > > > > > > > > > > > > > > > > muy anidada",
                "- uno\n- dos\n  - hijo\n  - otro\n    1. nieto\n- tres\n\n- tras blanco\n\ntexto",
                "1. a\n2. b\n- c\n10. d\n\t- con tabulador\n * asterisco",
                "- [ ] por hacer\n- [x] hecha\n- [X] mayúscula\n- [] no\n- [ ]\n- [x]sin espacio\n1. [ ] numerada",
                "| a | b |\n|---|:-:|\n| 1 | **2** |\n| solo |\n| 1 | 2 | 3 |\n\na|b\n-|-\n",
                "a | b\n--- | ---\nsin barra\n\n| mal |\n| -- | -- |\n|x|\n|a|\n",
                "`code <x>` **negrita** *cursiva* ~~tachado~~ ``vacío`` ** no ** * no* *no * 2*3*4 ***x***",
                "**sin cerrar\n*sin cerrar\n~~sin cerrar\n`sin cerrar\n[sin](cerrar",
                "[web](https://example.com/?a=1&b=\"2\") [HTTP](HTTP://x) [js](javascript:alert(1)) "
                        + "[rel](../x.md) [**n**]( http://y ) [vacío]() [x] (y)",
                "<script>alert('x')</script> & \"comillas\" 'simples'",
                "😀 **ñandú** 😀\n- [ ] 😀 tarea\n> - [x] en cita 😀\r\n- [ ] tras CRLF",
                // Espacios y dígitos que \s y \d de Java no reconocen.
                "#\u00a0no es título\n\u00a0\n\u2003\n-\u00a0no es lista\n١. tampoco\n\u00a0- sangría rara",
                "# a\u2028b\n- c\u2029d\ne\u0085f",
                "-\n- \n-  dos espacios\n*\n**\n",
        };
        List<Object> out = new ArrayList<>();
        for (String note : notes) {
            List<Object> boxes = new ArrayList<>();
            int lines = note.split("\n", -1).length;
            for (int line = 0; line <= lines; line++) {
                int offset = Markdown.taskBoxOffset(note, line);
                if (offset >= 0) {
                    boxes.add(map("line", (long) line, "utf16Offset", (long) offset));
                }
            }
            out.add(map("source", note, "html", Markdown.toHtml(note), "taskBoxes", boxes,
                    "words", (long) NoteStats.words(note), "chars", (long) NoteStats.chars(note)));
        }
        json("markdown.json", out);
        noteEditing(notes);
    }

    /** Tramos de color y barra de formato del editor de notas, que la versión Rust lleva a TypeScript. */
    private static void noteEditing(String[] notes) throws IOException {
        List<Object> spans = new ArrayList<>();
        for (String note : notes) {
            List<Object> found = new ArrayList<>();
            for (MarkdownSpans.Span span : MarkdownSpans.find(note)) {
                found.add(map("start", (long) span.start, "end", (long) span.end, "kind", camel(span.kind.name())));
            }
            spans.add(map("source", note, "spans", found));
        }
        String[] texts = {"", "uno", "uno\ndos\n", "# Uno\n## dos\n### tres\n#### cuatro", "- a\nb\n- [ ] c\n> d\n",
                "antes **medio** después\n\nfin", "\n\n", "```\nx\n```"};
        List<Object> edits = new ArrayList<>();
        for (String text : texts) {
            int length = text.length();
            int[][] selections = {{0, 0}, {length, length}, {0, length}, {length / 2, length / 2},
                    {length / 3, 2 * length / 3}, {Math.min(1, length), Math.min(4, length)}};
            for (MarkdownFormat.Action action : MarkdownFormat.Action.values()) {
                for (int[] selection : selections) {
                    MarkdownFormat.Edit edit = MarkdownFormat.apply(action, text, selection[0], selection[1], "texto");
                    edits.add(map("action", camel(action.name()), "text", text,
                            "from", (long) selection[0], "to", (long) selection[1],
                            "result", edit.text, "selStart", (long) edit.selStart, "selEnd", (long) edit.selEnd));
                }
            }
        }
        json("note-editing.json", map("spans", spans, "edits", edits));
    }

    /** CODE_BLOCK -> codeBlock, como se llaman en TypeScript. */
    private static String camel(String constant) {
        String[] parts = constant.toLowerCase(Locale.ROOT).split("_");
        StringBuilder name = new StringBuilder(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            name.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return name.toString();
    }

    // ---------------------------------------------------------------- ayuda

    private static void help() throws Exception {
        HelpBook book = HelpBook.load(root.resolve("ayuda"));
        List<Object> topics = new ArrayList<>();
        for (HelpBook.Topic t : book.getTopics()) {
            topics.add(map("file", t.getFile(), "title", t.getTitle(), "html", t.getHtml(), "text", t.getText()));
        }
        String[] queries = {
                "", "   ", "java", "versión", "VERSION", "ctrl enter", "Ctrl+Enter", "atajos", "record switch",
                "stream map", "a", "ó", "kotlin consola", "xyzxyz", "java xyzxyz", "  Java\t11  ", "notas markdown",
        };
        List<Object> searches = new ArrayList<>();
        for (String query : queries) {
            List<Object> hits = new ArrayList<>();
            for (HelpSearch.Hit hit : HelpSearch.search(book.getTopics(), query)) {
                hits.add(map("file", hit.getTopic().getFile(), "score", (long) hit.getScore(),
                        "snippet", hit.getSnippet()));
            }
            searches.add(map("query", query, "hits", hits));
        }

        List<Object> folds = new ArrayList<>();
        Method fold = method(HelpSearch.class, "fold", 1);
        for (String text : new String[]{
                "ÁÉÍÓÚÜÑÇ áéíóúüñç", "İIıi ẞß ŒœÆæ ØøŁł", "ΆΈΉ Ёй", "한글 ｆｕｌｌ Ⅳ ①", "a\u0301 e\u0308 \u0301",
                "😀 𝔄", "ǅǈǋ"}) {
            folds.add(map("text", text, "folded", fold.invoke(null, text)));
        }

        List<Object> titles = new ArrayList<>();
        Method titleOf = method(HelpBook.class, "titleOf", 1);
        Method plainText = method(HelpBook.class, "plainText", 1);
        for (String html : new String[]{
                "<html><HEAD><title>\n A &amp;lt; B </title></HEAD><body><p>x&#39;y</p>\n\n<br/>z &nbsp; &copy;</body></html>",
                "<body>sin título <code>&lt;T&gt;</code></body>"}) {
            titles.add(map("html", html, "title", titleOf.invoke(null, html), "text", plainText.invoke(null, html)));
        }
        json("help.json", map("topics", topics, "searches", searches, "folds", folds, "pages", titles));
    }

    // ---------------------------------------------------------------- datos en disco

    private static final String SPECIAL = "comillas \" barra \\ / tab\t cr\r lf\n ctrl\u0001\b\f ñ á 😀 \u2028";

    /** Archivos tal como los escribe la app Java: la versión Rust debe leerlos y reescribirlos sin cambios. */
    private static void data() throws Exception {
        Path data = fixtures.resolve("data");
        delete(data);
        SessionStore store = new SessionStore(data);

        Session full = new Session(id(1), "Dos sumas " + SPECIAL, "twoSum", "class Solution {\n\t// " + SPECIAL + "\n}\n",
                1798000000000L, 1798000123456L);
        full.statement = "Enunciado\n" + SPECIAL;
        full.constraints = "1 <= n <= 10^4";
        full.origin = "https://leetcode.com/problems/two-sum/";
        full.notes = "Notas personales";
        full.setJdkHome("C:\\Program Files\\Java\\jdk-17");
        full.signature = signature(Arrays.asList("nums", "target"), Arrays.asList("int[]", "int"), "int[]", -1);
        TestCase example = testCase("Ejemplo 1", "nums = [2,7,11,15], target = 9", "[0,1]", full.signature);
        example.example = true;
        example.provenance = "Generado · semilla 1";
        TestCase pending = testCase("Sin esperado", "nums = [], target = 0", "", full.signature);
        pending.hasExpected = false;
        full.getCases().add(example);
        full.getCases().add(pending);
        full.getVersions().add(new Session.Version("v1", 1798000100000L, "class Solution {}\n"));
        full.getVersions().add(new Session.Version("v2 " + SPECIAL, 1798000120000L, ""));
        save(store, full);

        Session sample = new Session(id(2), "Sesión nueva", "canMakeArithmeticProgression", Session.SAMPLE_CODE,
                1797900000000L, 1797900000000L);
        for (TestCase c : Session.defaultCases("JAVA")) {
            c.id = "caso-java-" + sample.getCases().size();
            sample.getCases().add(c);
        }
        save(store, sample);

        Session kotlin = new Session(id(3), "Kotlin", "", Session.SAMPLE_KOTLIN, 1797800000000L, 1797800000000L);
        kotlin.setLanguage("KOTLIN");
        for (TestCase c : Session.defaultCases("KOTLIN")) {
            c.id = "caso-kotlin-" + kotlin.getCases().size();
            c.language = "KOTLIN";
            kotlin.getCases().add(c);
        }
        save(store, kotlin);

        store.writeState(false, full.getId());
        write(data.resolve("problem.codebench.json"), ProblemFiles.exportProblem(full));

        Config config = new Config(data);
        config.setLanguage("en");
        config.setEditorFontSize(16);
        config.setTabSize(2);
        config.setWordWrap(true);
        config.addJdkFolder(Paths.get("C:\\Java\\jdk-17"));
        config.addJdkFolder(Paths.get("D:\\Herramientas\\JDK ñ"));

        OnliCodeState onli = new OnliCodeState(data);
        onli.setLastMode("onlicode");
        onli.setLastProjectPath("C:\\Proyectos\\Demo");
        onli.setActiveFile("C:\\Proyectos\\Demo\\Main.java");
        onli.setCursorPosition(1234);
        onli.setNotesLight(true);
        onli.setNotesViewFont("Segoe UI");
        for (int i = 1; i <= 12; i++) {
            onli.addRecentProject("p" + i, "C:\\Proyectos\\p" + i);
        }
        onli.addRecentProject("p5", "C:\\Proyectos\\p5");
        onli.getPanelPrefs("C:\\Proyectos\\Demo").setNotesVisible(true);
        onli.getPanelPrefs("C:\\Proyectos\\Otro").setExplorerVisible(false);
        onli.getPanelPrefs("C:\\PROYECTOS\\demo\\.\\").setConsoleVisible(true);
        onli.save();
    }

    private static String id(int n) {
        return "00000000-0000-4000-8000-00000000000" + n;
    }

    private static void save(SessionStore store, Session session) {
        if (!store.save(session)) {
            throw new IllegalStateException("No se guardó " + session.getName());
        }
    }

    /** Entradas antiguas, incompletas o dañadas, y lo que Java escribe después de leerlas. */
    private static void compatibility() throws IOException {
        Path temp = Files.createTempDirectory("golden");
        try {
            String minimal = "{\"id\":\"x\",\"name\":\"n\",\"method\":\"m\",\"code\":\"c\",\"createdAt\":1,\"updatedAt\":2,"
                    + "\"cases\":[],\"versions\":[]}";
            String[] sessions = {
                    minimal,
                    minimal.replace("\"versions\":[]", "\"versions\":[],\"desconocida\":1,\"language\":\"KOTLIN\""),
                    minimal.replace("\"cases\":[]", "\"cases\":[{\"name\":\"a\",\"input\":\"1\",\"expected\":\"1\",\"id\":\"i\"}]"),
                    minimal.replace("\"createdAt\":1", "\"createdAt\":1.9"),
                    minimal.replace("\"createdAt\":1,", ""),
                    minimal.replace(",\"cases\":[]", ""),
                    minimal.replace("\"cases\":[]", "\"cases\":[{\"name\":\"a\",\"input\":\"1\"}]"),
                    "no es json",
            };
            List<Object> sessionResults = new ArrayList<>();
            for (int i = 0; i < sessions.length; i++) {
                Path dir = temp.resolve("s" + i);
                write(dir.resolve("sessions/x.json"), sessions[i]);
                SessionStore store = new SessionStore(dir);
                Session loaded = store.load("x");
                String rewritten = null;
                if (loaded != null) {
                    save(store, loaded);
                    rewritten = read(dir.resolve("sessions/x.json"));
                }
                sessionResults.add(map("input", sessions[i], "rewritten", rewritten));
            }

            List<Object> states = new ArrayList<>();
            String[] stateInputs = {"{}", "{\"cleanExit\":false}", "{\"cleanExit\":\"false\",\"lastSessionId\":\"a\"}",
                    "{\"cleanExit\":true,\"lastSessionId\":null}", "[]", "{\"lastSessionId\":1}", ""};
            for (int i = 0; i < stateInputs.length; i++) {
                Path dir = temp.resolve("e" + i);
                write(dir.resolve("state.json"), stateInputs[i]);
                SessionStore.State state = new SessionStore(dir).readState();
                states.add(map("input", stateInputs[i], "cleanExit", state.isCleanExit(),
                        "lastSessionId", state.getLastSessionId()));
            }

            List<Object> configs = new ArrayList<>();
            String[] configInputs = {"{}", "{\"language\":\"fr\",\"theme\":\"azul\",\"editorFontSize\":100,\"tabSize\":1}",
                    "{\"editorFontSize\":7.9,\"tabSize\":\"4\",\"wordWrap\":\"true\",\"extraJdkFolders\":[\"C:\\\\a\"]}",
                    "{\"language\":\"en\",\"theme\":\"light\",\"sobra\":1}", "roto"};
            for (int i = 0; i < configInputs.length; i++) {
                Path dir = temp.resolve("c" + i);
                write(dir.resolve("config.json"), configInputs[i]);
                Config config = new Config(dir);
                config.setWordWrap(config.isWordWrap()); // obliga a guardar sin cambiar nada
                configs.add(map("input", configInputs[i], "rewritten", read(dir.resolve("config.json"))));
            }

            List<Object> onlicode = new ArrayList<>();
            String[] onliInputs = {
                    "{}",
                    "{\"lastMode\":\"otro\",\"explorerVisible\":false,\"cursorPosition\":2.7,\"notesEditorFont\":3}",
                    "{\"recentProjects\":[{\"name\":\"a\"},{\"name\":\"b\",\"path\":\"C:\\\\b\"},7],"
                            + "\"projectPanels\":{\"c:\\\\z\":{},\"c:\\\\a\":{\"explorer\":false,\"notes\":\"true\"},\"mal\":1}}",
                    "{\"lastProjectPath\":5}",
                    "roto",
            };
            for (int i = 0; i < onliInputs.length; i++) {
                Path dir = temp.resolve("o" + i);
                write(dir.resolve("onlicode-state.json"), onliInputs[i]);
                new OnliCodeState(dir).save();
                onlicode.add(map("input", onliInputs[i], "rewritten", read(dir.resolve("onlicode-state.json"))));
            }
            json("compatibility.json", map("sessions", sessionResults, "states", states, "configs", configs,
                    "onlicode", onlicode));
        } finally {
            delete(temp);
        }
    }

    // ---------------------------------------------------------------- estado de OnliCode e historial

    private static void onlicode() throws Exception {
        List<Object> keys = new ArrayList<>();
        Method projectKey = method(OnliCodeState.class, "projectKey", 1);
        for (String path : new String[]{
                "C:\\Proyectos\\Demo", "C:\\Proyectos\\Demo\\", "c:/proyectos//DEMO/./src/..", "C:\\", "C:\\a\\..\\..",
                "C:\\ÁRBOL Ñandú İ", "D:\\con espacio \\x", "\\\\Servidor\\Recurso\\x\\", "C:\\punto.\\fin"}) {
            keys.add(map("path", path, "key", projectKey.invoke(null, path)));
        }

        // Más proyectos de los que se recuerdan, y uno antiguo que vuelve a abrirse antes del último.
        List<Object> opened = new ArrayList<>();
        for (int i = 1; i <= 52; i++) {
            opened.add("C:\\lru\\p" + i);
        }
        opened.add(51, "C:\\lru\\p3");
        Path temp = Files.createTempDirectory("golden");
        try {
            OnliCodeState state = new OnliCodeState(temp);
            for (Object path : opened) {
                state.getPanelPrefs((String) path);
            }
            state.save();
            json("onlicode.json", map("projectKeys", keys,
                    "lru", map("opened", opened, "saved", read(temp.resolve("onlicode-state.json")))));
        } finally {
            delete(temp);
        }
    }

    /** El esquema de history.db y las filas que deja History.record (sin la fecha, que cambia). */
    private static void history() throws Exception {
        Path temp = Files.createTempDirectory("golden");
        try {
            Path file = temp.resolve("history.db");
            History history = History.open(file);
            history.record("s1", "RUN", "OK", "Ejecución correcta " + SPECIAL, 512.5, 1.25, 80.0, 1024L, 268435456L, 4096L);
            history.record("s1", "TEST", "TIMEOUT", null, null, null, null, null, null, null);
            history.record("s2", "TEST", "FAILED", "", 0.0, -1.0, 0.0, 0L, -1L, Long.MAX_VALUE);
            List<Object> rows = new ArrayList<>();
            String schema;
            String journal;
            try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
                 Statement statement = connection.createStatement()) {
                try (ResultSet result = statement.executeQuery("SELECT sql FROM sqlite_master WHERE name='executions'")) {
                    result.next();
                    schema = result.getString(1);
                }
                try (ResultSet result = statement.executeQuery("PRAGMA journal_mode")) {
                    result.next();
                    journal = result.getString(1);
                }
                // quote() distingue NULL, enteros, reales y texto tal como quedan guardados.
                String columns = "id, session_id, kind, status, summary, compile_ms, run_ms, jvm_ms, heap_used_bytes, "
                        + "heap_max_bytes, jvm_used_bytes";
                StringBuilder query = new StringBuilder("SELECT ");
                for (String column : columns.split(", ")) {
                    query.append("quote(").append(column).append("), ");
                }
                query.setLength(query.length() - 2);
                try (ResultSet result = statement.executeQuery(query + " FROM executions ORDER BY id")) {
                    ResultSetMetaData metadata = result.getMetaData();
                    while (result.next()) {
                        List<Object> row = new ArrayList<>();
                        for (int i = 1; i <= metadata.getColumnCount(); i++) {
                            row.add(result.getString(i));
                        }
                        rows.add(row);
                    }
                }
            }
            json("history.json", map("schema", schema, "journalMode", journal, "rows", rows));
        } finally {
            delete(temp);
        }
    }

    // ---------------------------------------------------------------- importar problemas

    private static void problems() throws IOException {
        String example = "{\"name\":\"e\",\"input\":\"n = 1\",\"expected\":\"true\",\"data\":true,\"id\":\"i\"}";
        String base = "{\"formatVersion\":1,\"title\":\"T\",\"method\":\"m\",\"signature\":{\"names\":[\"n\"],"
                + "\"types\":[\"int\"],\"returns\":\"boolean\",\"observedArgument\":-1},\"notes\":\"privadas\","
                + "\"examples\":[" + example + "]}";
        String[] inputs = {
                base,
                base.replace("\"formatVersion\":1", "\"formatVersion\":1.0"),
                base.replace("\"formatVersion\":1", "\"formatVersion\":2"),
                base.replace("\"formatVersion\":1", "\"formatVersion\":\"1\""),
                base.replace("\"title\":\"T\"", "\"title\":\"  \""),
                base.replace("\"title\":\"T\",", ""),
                base.replace("\"method\":\"m\"", "\"language\":\"SCALA\""),
                base.replace("\"input\":\"n = 1\"", "\"input\":\"n = x\""),
                base.replace("\"examples\":[" + example + "]", "\"examples\":[]"),
                base.replace(",\"examples\":[" + example + "]", ""),
                // Los casos juez que añade la versión Rust: Java abre la ficha y no los conserva.
                base.replace("\"examples\":", "\"judge\":{\"timeLimitMs\":2000,\"cases\":[{\"input\":\"n = 1\",\"expected\":\"true\"}]},"
                        + "\"examples\":"),
        };
        List<Object> imports = new ArrayList<>();
        for (String input : inputs) {
            String exported = null;
            String error = null;
            try {
                // Exportar lo importado deja fuera los ids y fechas nuevos, así que el resultado es estable.
                exported = ProblemFiles.exportProblem(ProblemFiles.importProblem(input));
            } catch (RuntimeException e) {
                error = e.getClass() == IllegalArgumentException.class ? e.getMessage() : e.getClass().getSimpleName();
            }
            imports.add(map("input", input, "exported", exported, "error", error));
        }

        List<Object> urls = new ArrayList<>();
        for (String url : new String[]{
                "https://leetcode.com/problems/two-sum/", "  HTTPS://LeetCode.com/problems/two-sum/description/  ",
                "https://leetcode.com/problems/two-sum?envType=x#a", "https://leetcode.com:443/problems/a1",
                "http://leetcode.com/problems/two-sum/", "https://user@leetcode.com/problems/two-sum/",
                "https://www.leetcode.com/problems/two-sum/", "https://leetcode.com/problems/Two-Sum/",
                "https://leetcode.com/problems/two-sum/solutions/", "https://leetcode.com/", "leetcode.com/problems/x",
                "https://leetcode.com/problems/a b"}) {
            String canonical = null;
            try {
                canonical = ProblemFiles.canonicalLeetCode(url);
            } catch (RuntimeException e) {
                // Rechazado: canonical queda en null.
            }
            urls.add(map("url", url, "canonical", canonical));
        }
        json("problems.json", map("imports", imports, "urls", urls));
    }

    // ---------------------------------------------------------------- utilidades

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static void json(String file, Object value) throws IOException {
        write(fixtures.resolve(file), Json.write(value));
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                Files.delete(path);
            }
        }
    }

    private static Object newInstance(String className) throws Exception {
        return Class.forName(className).getDeclaredConstructor().newInstance();
    }

    /** Método declarado en la clase con ese nombre y número de parámetros, aunque no sea público. */
    private static Method method(Class<?> type, String name, int parameters) {
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameters) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(type.getName() + " no tiene " + name);
    }

    private static Object call(Class<?> type, Object target, String name, Object... args)
            throws InvocationTargetException, IllegalAccessException {
        return method(type, name, args.length).invoke(target, args);
    }
}
