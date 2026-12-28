import codebench.engine.*;
import codebench.storage.*;
import java.nio.file.*;
import java.util.*;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Regression checks for the problem workflow, using disposable workspaces. */
public final class LeetWorkspaceCheck {
    private static int assertions;
    private static Path root;

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("codebench-leet-check-");
        try {
            for (Language language : Language.values()) checkEngine(language);
            checkFiles();
            checkTypedRules();
            checkGenerator();
            checkCasesPanel();
            checkStorage();
            checkFetch();
            System.out.println("Leet workspace checks passed: " + assertions);
        } finally {
            try (java.util.stream.Stream<Path> files = Files.walk(root)) {
                for (Path path : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator)
                    Files.deleteIfExists(path);
            }
        }
    }

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static TestCase typed(String type, String input, String returns, String expected) {
        TestCase c = new TestCase("example", "value = " + input, expected);
        c.data = true;
        c.signature = new ProblemSignature();
        c.signature.names.add("value");
        c.signature.types.add(type);
        c.signature.returns = returns;
        return c;
    }

    /** Entorno de la comprobación: el JDK que la ejecuta y, para Kotlin, un JDK 17 o posterior que compile. */
    private static Environment environment(Language language) {
        Toolchain running = new Toolchain(Paths.get(System.getProperty("java.home")),
                String.valueOf(Runtime.version().feature()));
        return new Environment(language, running, JdkLocator.kotlinCompiler(JdkLocator.find(Collections.emptyList())));
    }

    private static TestRunReport run(Language language, String java, String kotlin, String method, TestCase c) {
        Environment env = environment(language);
        TestRunReport report = new TestRunner(root).runAll(language == Language.JAVA ? java : kotlin,
                "Solution", method, Collections.singletonList(c), 5000, env);
        check(report.isCompiled(), language + " compile: " + report.getCompileMessages());
        return report;
    }

    private static void passed(TestRunReport report) {
        TestResult result = report.getResults().get(0);
        check(result.getStatus() == TestResult.Status.PASSED,
                result.getStatus() + " " + result.getActual() + " " + result.getMessage());
    }

    private static void checkEngine(Language language) {
        TestCase sum = typed("int[]", "[2,7,11,15]", "int[]", "[0,1]");
        sum.signature.names.set(0, "nums");
        sum.signature.names.add("target");
        sum.signature.types.add("int");
        sum.setInput("nums = [2,7,11,15], target = 9");
        passed(run(language,
                "class Solution { public int[] solve(int[] nums,int target) { for(int i=0;i<nums.length;i++) for(int j=i+1;j<nums.length;j++) if(nums[i]+nums[j]==target)return new int[]{i,j};return new int[0];}}",
                "class Solution { fun solve(nums:IntArray,target:Int):IntArray { for(i in nums.indices) for(j in i+1 until nums.size) if(nums[i]+nums[j]==target) return intArrayOf(i,j); return intArrayOf() }}",
                "solve", sum));
        TestCase text = typed("String", "\" a, = b \"", "String", "\" a, = b \"");
        String javaText = "class Solution { public String solve(String value){return value;} }";
        String kotlinText = "class Solution { fun solve(value:String):String = value }";
        passed(run(language, javaText, kotlinText, "solve", text));
        text.setExpected("\"a, = b\"");
        check(run(language, javaText, kotlinText, "solve", text).getResults().get(0).getStatus()
                == TestResult.Status.FAILED, "String spaces");
        passed(run(language,
                "class Solution { public ListNode solve(ListNode value){ ListNode prev=null; while(value!=null){ListNode next=value.next; value.next=prev;prev=value;value=next;}return prev;}}",
                "class Solution { fun solve(value:ListNode?):ListNode? { var cur=value; var prev:ListNode?=null; while(cur!=null){val next=cur.next;cur.next=prev;prev=cur;cur=next};return prev }}",
                "solve", typed("ListNode", "[1,2,3]", "ListNode", "[3,2,1]")));
        passed(run(language,
                "class Solution { public TreeNode solve(TreeNode value){if(value==null)return null;TreeNode t=value.left;value.left=solve(value.right);value.right=solve(t);return value;}}",
                "class Solution { fun solve(value:TreeNode?):TreeNode? { if(value==null)return null;val t=value.left;value.left=solve(value.right);value.right=solve(t);return value }}",
                "solve", typed("TreeNode", "[4,2,7,null,3]", "TreeNode", "[4,7,2,null,null,3]")));
        TestCase mutable = typed("int[]", "[0,1,0,3,12]", "void", "[1,3,12,0,0]");
        mutable.signature.observedArgument = 0;
        passed(run(language,
                "class Solution { public void solve(int[] value){int p=0;for(int v:value)if(v!=0)value[p++]=v;while(p<value.length)value[p++]=0;}}",
                "class Solution { fun solve(value:IntArray){var p=0;for(v in value)if(v!=0)value[p++]=v;while(p<value.size)value[p++]=0} }",
                "solve", mutable));
        TestCase legacy = new TestCase("legacy", language == Language.JAVA ? "new int[]{1,2}" : "intArrayOf(1,2)", "[1, 2]");
        passed(run(language, "class Solution { public int[] solve(int[] value){return value;}}",
                "class Solution { fun solve(value:IntArray):IntArray=value }", "solve", legacy));
        // La comparación de listas es ordenada: [1,0] no vale para [0,1].
        TestCase order = typed("int[]", "[2,7,11,15]", "int[]", "[0,1]");
        order.signature.names.set(0, "nums");
        order.signature.names.add("target");
        order.signature.types.add("int");
        order.setInput("nums = [2,7,11,15], target = 9");
        check(run(language,
                "class Solution { public int[] solve(int[] nums,int target){return new int[]{1,0};}}",
                "class Solution { fun solve(nums:IntArray,target:Int):IntArray = intArrayOf(1,0) }",
                "solve", order).getResults().get(0).getStatus() == TestResult.Status.FAILED, "orden de la lista");
        // Lista vacía: ida y vuelta con null como valor de retorno.
        passed(run(language, "class Solution { public ListNode solve(ListNode value){return value;}}",
                "class Solution { fun solve(value:ListNode?):ListNode? = value }", "solve",
                typed("ListNode", "[]", "ListNode", "[]")));
        // Ciclo en el resultado: termina con error y no se queda colgado.
        check(run(language,
                "class Solution { public ListNode solve(ListNode value){ListNode n=new ListNode(1);n.next=n;return n;}}",
                "class Solution { fun solve(value:ListNode?):ListNode? { val n=ListNode(1); n.next=n; return n } }",
                "solve", typed("ListNode", "[1]", "ListNode", "[1]")).getResults().get(0).getStatus()
                == TestResult.Status.ERROR, "ciclo debe terminar con error");
        // Comparación de versiones: mismo criterio por caso que «Probar».
        Environment env = environment(language);
        VersionComparator comparer = new VersionComparator(new TestRunner(root));
        List<TestCase> echo = Collections.singletonList(typed("String", "\" a \"", "String", "\" a \""));
        String code = language == Language.JAVA ? javaText : kotlinText;
        String trimmed = language == Language.JAVA
                ? "class Solution { public String solve(String value){return value.trim();} }"
                : "class Solution { fun solve(value:String):String = value.trim() }";
        VersionComparator.Row right = comparer.compare(new VersionComparator.Candidate("ok", code),
                "Solution", "solve", echo, 2, 5000, env);
        check(right.isCompiled() && right.getPassed() == 1 && right.getTotal() == 1, "comparar: acierto");
        VersionComparator.Row different = comparer.compare(new VersionComparator.Candidate("trim", trimmed),
                "Solution", "solve", echo, 1, 5000, env);
        check(different.isCompiled() && different.getPassed() == 0, "comparar: resultado distinto");
        VersionComparator.Row broken = comparer.compare(new VersionComparator.Candidate("roto", "class Solution {"),
                "Solution", "solve", echo, 1, 5000, env);
        check(!broken.isCompiled() && broken.getPassed() == 0, "comparar: no compila");
    }

    /** Reglas del motor tipado sin compilar: campos, errores que nombran el campo y tipos recursivos. */
    private static void checkTypedRules() {
        ProblemSignature s = new ProblemSignature();
        s.names.add("nums");
        s.types.add("int[]");
        s.names.add("target");
        s.types.add("int");
        s.returns = "int[]";
        TestCase c = new TestCase("manual", "nums = [2,7,11,15], target = 9", "[0,1]");
        c.data = true;
        c.signature = s;
        codebench.engine.TypedData.validate(c);

        java.util.Map<String, String> fields = codebench.engine.TypedData.fieldsOf("s = \"a, = b\", n = 3");
        check("\"a, = b\"".equals(fields.get("s")) && "3".equals(fields.get("n")), "fieldsOf con comas en cadenas");
        check("s = \"a, = b\", n = 3".equals(codebench.engine.TypedData.inputOf(fields)), "inputOf ida y vuelta");

        expectTypedError(c, "nums = [2,7], target = 9, extra = 1", "extra");
        TestCase valid = c.copy();
        valid.signature = s;
        valid.setInput("nums = [], target = -5");
        codebench.engine.TypedData.validate(valid);
        expectTypedError(c, "nums = [2,7], nums = [1], target = 9", "nums");
        expectTypedError(c, "nums = [2,7]", "target");
        expectTypedError(c, "nums = [2,7], target = x", "target");
        expectTypedError(c, "nums = [2.5], target = 9", "nums");

        ProblemSignature tree = new ProblemSignature();
        tree.names.add("root");
        tree.types.add("TreeNode");
        tree.returns = "TreeNode";
        TestCase t = new TestCase("tree", "root = []", "[]");
        t.data = true;
        t.signature = tree;
        codebench.engine.TypedData.validate(t);
        expectTypedError(t, "root = [1,null,null,2]", "root");

        ProblemSignature bad = new ProblemSignature();
        bad.names.add("nums");
        bad.types.add("int[]");
        bad.names.add("target");
        bad.types.add("int");
        bad.returns = "int";
        bad.observedArgument = 1;
        try {
            bad.validate();
            check(false, "observar un int debía fallar");
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage().contains("target"), "observar un int: " + ex.getMessage());
        }
    }

    private static void expectTypedError(TestCase base, String input, String field) {
        TestCase copy = base.copy();
        copy.signature = base.signature;
        copy.setInput(input);
        try {
            codebench.engine.TypedData.validate(copy);
        } catch (IllegalArgumentException ex) {
            check(ex.getMessage() != null && ex.getMessage().contains(field),
                    "el error debe nombrar " + field + ": " + ex.getMessage());
            return;
        }
        check(false, "debía fallar: " + input);
    }

    /** Generador por firma: admisión, reproducibilidad, procedencia y mismos datos en Java y Kotlin. */
    private static void checkGenerator() {
        ProblemSignature s = new ProblemSignature();
        s.names.add("nums");
        s.types.add("int[]");
        s.names.add("target");
        s.types.add("int");
        s.returns = "int[]";
        check(codebench.engine.CaseGenerator.unsupported(s) == null, "firma con enteros y arreglos admitida");
        ProblemSignature text = new ProblemSignature();
        text.names.add("value");
        text.types.add("String");
        text.returns = "String";
        check("gen.unsupported".equals(codebench.engine.CaseGenerator.unsupported(text)), "String sin generador");
        check("gen.unsupported".equals(codebench.engine.CaseGenerator.unsupported(null)), "sin firma sin generador");

        java.util.Set<codebench.engine.CaseGenerator.Kind> kinds =
                java.util.EnumSet.allOf(codebench.engine.CaseGenerator.Kind.class);
        String javaRef = "class Solution { public int[] solve(int[] nums,int target){int[] r=nums.clone();java.util.Arrays.sort(r);return r;}}";
        String kotlinRef = "class Solution { fun solve(nums:IntArray,target:Int):IntArray = nums.sortedArray() }";
        List<TestCase> first = codebench.engine.CaseGenerator.generate(
                new codebench.engine.CaseGenerator.Settings(42L, 4, 2, 6, -10, 10, kinds), s, "ref", javaRef);
        List<TestCase> again = codebench.engine.CaseGenerator.generate(
                new codebench.engine.CaseGenerator.Settings(42L, 4, 2, 6, -10, 10, kinds), s, "ref", javaRef);
        List<TestCase> other = codebench.engine.CaseGenerator.generate(
                new codebench.engine.CaseGenerator.Settings(43L, 4, 2, 6, -10, 10, kinds), s, "ref", javaRef);
        for (int i = 0; i < first.size(); i++) {
            TestCase c = first.get(i);
            check(c.getInput().equals(again.get(i).getInput()), "misma semilla, mismos datos");
            check(c.data && !c.hasExpected && c.getExpected().isEmpty(), "caso generado sin esperado");
            check(c.provenance.contains("42") && c.provenance.contains(
                    codebench.engine.CaseGenerator.revisionOf(javaRef)), "procedencia con semilla y revisión");
            codebench.engine.TypedData.validate(c);
        }
        check(!first.get(0).getInput().equals(other.get(0).getInput()), "otra semilla, otros datos");

        // La misma entrada generada da el mismo resultado en Java y en Kotlin.
        TestCase sample = first.get(0);
        String javaOut = run(Language.JAVA, javaRef, kotlinRef, "solve", sample).getResults().get(0).getActual();
        String kotlinOut = run(Language.KOTLIN, javaRef, kotlinRef, "solve", sample).getResults().get(0).getActual();
        check(javaOut.equals(kotlinOut) && !javaOut.isEmpty(), "Java y Kotlin: " + javaOut + " / " + kotlinOut);
    }

    private static void checkFiles() {
        Session s = Session.blank("Exercise");
        s.statement = "# Example";
        s.notes = "PERSONAL NOTE";
        s.setCode("PERSONAL CODE");
        s.origin = ProblemFiles.canonicalLeetCode("https://leetcode.com/problems/two-sum/description/?envType=x");
        check(s.origin.equals("https://leetcode.com/problems/two-sum/"), "canonical URL");
        TestCase c = typed("int[]", "[]", "int[]", "[]");
        c.example = true;
        s.signature = c.signature;
        s.getCases().add(c);
        String exported = ProblemFiles.exportProblem(s);
        check(!exported.contains("PERSONAL"), "private work excluded");
        Session imported = ProblemFiles.importProblem(exported);
        check(imported.statement.equals(s.statement) && imported.getCases().size() == 1, "round trip");
        check(!imported.getId().equals(s.getId()), "independent session");
        SessionStore store = new SessionStore(root);
        check(store.save(s), "save");
        Session restored = store.load(s.getId());
        check(restored.notes.equals(s.notes) && restored.getCases().get(0).data, "restore");
        TestCase invalid = typed("int", "2147483648", "int", "0");
        try { TypedData.validate(invalid); throw new AssertionError("range"); }
        catch (IllegalArgumentException expected) { assertions++; }
    }

    /** Formato de sesión anterior a la ficha: sin campos nuevos, debe seguir abriendo. */
    private static final String OLD_JSON = "{\"id\":\"antigua\",\"name\":\"Antigua\",\"method\":\"twoSum\","
            + "\"code\":\"class Solution {}\",\"createdAt\":1,\"updatedAt\":2,\"language\":\"JAVA\","
            + "\"jdkHome\":null,\"cases\":[{\"name\":\"caso\",\"input\":\"new int[]{1}, 1\",\"expected\":\"[0]\"}],"
            + "\"versions\":[]}";

    /** Sesiones: identificador propio, formato anterior, orden de ejemplos y escritura fallida. */
    private static void checkStorage() throws Exception {
        SessionStore store = new SessionStore(root);
        Path dir = (Path) field(store, "sessionsDir");
        Session a = Session.blank("Mismo título");
        Session b = Session.blank("Mismo título");
        a.notes = "NOTA A";
        b.notes = "NOTA B";
        check(store.save(a) && store.save(b), "dos sesiones con el mismo título");
        check(store.load(a.getId()).notes.equals("NOTA A") && store.load(b.getId()).notes.equals("NOTA B"),
                "notas por identificador");

        Files.write(dir.resolve("antigua.json"), OLD_JSON.getBytes(StandardCharsets.UTF_8));
        Session old = store.load("antigua");
        check(old != null && old.getMethod().equals("twoSum") && old.getCode().equals("class Solution {}")
                && old.getLanguage().equals("JAVA") && old.statement.isEmpty() && old.signature == null, "formato anterior");
        TestCase oldCase = old.getCases().get(0);
        check(old.getCases().size() == 1 && oldCase.getInput().equals("new int[]{1}, 1")
                && oldCase.getExpected().equals("[0]") && !oldCase.example && !oldCase.data, "casos anteriores");
        check(store.save(old) && store.load("antigua").getCases().size() == 1, "guardar de nuevo el formato anterior");

        Session ordered = Session.blank("Orden");
        for (String name : Arrays.asList("c", "a", "b")) {
            TestCase e = typed("int[]", "[]", "int[]", "[]");
            e.setName(name);
            e.example = true;
            ordered.signature = e.signature;
            ordered.getCases().add(e);
        }
        Session back = ProblemFiles.importProblem(ProblemFiles.exportProblem(ordered));
        List<String> names = new ArrayList<>();
        for (TestCase c : back.getCases()) {
            names.add(c.getName());
        }
        check(names.equals(Arrays.asList("c", "a", "b")), "orden de ejemplos al exportar");

        Path target = root.resolve("previo.codebench.json");
        ProblemFiles.write(target, "VERSION PREVIA");
        boolean failed = false;
        try {
            ProblemFiles.write(target, "\uD800");
        } catch (Exception expected) {
            failed = true;
        }
        check(failed && Files.readString(target).equals("VERSION PREVIA"),
                "escritura fallida: el archivo previo sigue legible");

        boolean profileRejected = false;
        try {
            ProblemFiles.canonicalLeetCode("https://leetcode.com/u/alguien/");
        } catch (IllegalArgumentException expected) {
            profileRejected = true;
        }
        check(profileRejected, "perfil de LeetCode rechazado como problema");
    }

    /** Descarga de fichas contra un servidor local: ficha, HTML, HTTP, versión, red y cancelación. */
    private static void checkFetch() throws Exception {
        Session sample = Session.blank("Desde URL");
        sample.statement = "# Enunciado\n\nTexto con \"comillas\" y saltos.";
        TestCase example = typed("int[]", "[]", "int[]", "[]");
        example.example = true;
        sample.signature = example.signature;
        sample.getCases().add(example);
        String ficha = ProblemFiles.exportProblem(sample);
        String incompatible = ficha.replaceFirst("\"formatVersion\"\\s*:\\s*1", "\"formatVersion\":2");

        com.sun.net.httpserver.HttpServer server =
                com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        }));
        serve(server, "/ok", 200, "application/json", ficha, 0);
        serve(server, "/html", 200, "text/html; charset=utf-8", "<!DOCTYPE html><html></html>", 0);
        serve(server, "/404", 404, "text/plain", "no existe", 0);
        serve(server, "/v2", 200, "application/json", incompatible, 0);
        serve(server, "/lenta", 200, "application/json", ficha, 3000);
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            HttpClient client = HttpClient.newHttpClient();
            Session loaded = ProblemFiles.fetchAsync(client, URI.create(base + "/ok")).get(10, TimeUnit.SECONDS);
            check(loaded.statement.equals(sample.statement) && loaded.getCases().size() == 1
                    && loaded.getCases().get(0).example, "ficha por URL");
            check(reasonOf(client, base + "/html") == ProblemFiles.FetchException.Reason.HTML, "respuesta HTML");
            check(reasonOf(client, base + "/404") == ProblemFiles.FetchException.Reason.HTTP, "código HTTP");
            check(reasonOf(client, base + "/v2") == ProblemFiles.FetchException.Reason.INCOMPATIBLE,
                    "versión incompatible");
            int freePort;
            try (ServerSocket socket = new ServerSocket(0)) {
                freePort = socket.getLocalPort();
            }
            check(reasonOf(client, "http://127.0.0.1:" + freePort + "/ok") == ProblemFiles.FetchException.Reason.NETWORK,
                    "red caída");
            CompletableFuture<Session> slow = ProblemFiles.fetchAsync(client, URI.create(base + "/lenta"));
            check(slow.cancel(true) && slow.isCancelled(), "cancelación");
        } finally {
            server.stop(0);
        }
    }

    private static void serve(com.sun.net.httpserver.HttpServer server, String path, int status, String type,
                              String body, long delayMs) {
        server.createContext(path, exchange -> {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", type);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    private static ProblemFiles.FetchException.Reason reasonOf(HttpClient client, String url) throws Exception {
        try {
            ProblemFiles.fetchAsync(client, URI.create(url)).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof ProblemFiles.FetchException) {
                return ((ProblemFiles.FetchException) ex.getCause()).getReason();
            }
        }
        return null;
    }

    /** Lógica de la tabla sin ventana: resultados ligados a la fila y a su entrada, no a su posición. */
    private static void checkCasesPanel() throws Exception {
        codebench.ui.TestCasesPanel panel = new codebench.ui.TestCasesPanel();
        TestCase first = new TestCase("Caso 1", "nums = [1]", "[1]");
        TestCase second = new TestCase("Caso 2", "nums = [2]", "[2]");
        panel.setState("twoSum", Arrays.asList(first, second));
        Object model = field(panel, "model");

        panel.selectCase(second.id);
        List<TestCase> run = panel.beginRun(true);
        check(run.size() == 1 && run.get(0).getName().equals("Caso 2"), "solo la fila activa");
        check(panel.selectedCaseName().equals("Caso 2"), "alcance: nombre de la fila");
        panel.showResult(new TestResult(0, TestResult.Status.PASSED, "[2]", 1L, 0L, ""));
        check(rowValue(model, 1, "result") != null, "resultado de la fila activa");

        panel.beginRun(true);
        call(model, "setValueAt", new Class<?>[]{Object.class, int.class, int.class}, "nums = [9]", 1, 2);
        panel.showResult(new TestResult(0, TestResult.Status.PASSED, "[2]", 1L, 0L, ""));
        check(rowValue(model, 1, "result") == null, "resultado tardío tras editar la entrada");
        call(model, "setValueAt", new Class<?>[]{Object.class, int.class, int.class}, "nums = [2]", 1, 2);
        panel.showResult(new TestResult(0, TestResult.Status.PASSED, "[2]", 1L, 0L, ""));
        check(rowValue(model, 1, "result") == null, "revertir la entrada no reactiva el resultado");

        panel.beginRun(false);
        call(model, "removeSelected", new Class<?>[]{int[].class}, (Object) new int[]{0});
        panel.showResult(new TestResult(0, TestResult.Status.PASSED, "[1]", 1L, 0L, ""));
        check(rowValue(model, 0, "result") == null, "resultado de fila borrada no llega a otra");
        panel.showResult(new TestResult(1, TestResult.Status.PASSED, "[2]", 1L, 0L, ""));
        check(rowValue(model, 0, "result") != null
                && ((TestCase) rowValue(model, 0, "testCase")).getName().equals("Caso 2"), "identidad de fila tras borrar");

        panel.beginRun(false);
        panel.cancelRun();
        panel.showResult(new TestResult(0, TestResult.Status.PASSED, "[2]", 1L, 0L, ""));
        check(rowValue(model, 0, "cancelled").equals(Boolean.TRUE) && rowValue(model, 0, "result") == null,
                "detenida: resultado tardío descartado");
    }

    private static Object field(Object target, String name) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        m.invoke(target, args);
    }

    private static Object rowValue(Object model, int index, String name) throws Exception {
        java.lang.reflect.Method m = model.getClass().getDeclaredMethod("rowAt", int.class);
        m.setAccessible(true);
        return field(m.invoke(model, index), name);
    }
}
