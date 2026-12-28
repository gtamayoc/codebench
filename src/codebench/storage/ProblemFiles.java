package codebench.storage;

import codebench.engine.ProblemSignature;
import codebench.engine.TestCase;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Versioned exercise exchange. Personal work belongs to SessionStore. */
public final class ProblemFiles {
    private ProblemFiles() {}

    public static Map<String, Object> caseMap(TestCase c) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", c.id);
        map.put("name", c.getName());
        map.put("input", c.getInput());
        map.put("expected", c.getExpected());
        map.put("example", c.example);
        map.put("data", c.data);
        map.put("hasExpected", c.hasExpected);
        map.put("language", c.language);
        map.put("provenance", c.provenance);
        return map;
    }

    public static TestCase readCase(Map<?, ?> map) {
        TestCase c = new TestCase(required(map, "name"), required(map, "input"), required(map, "expected"));
        c.id = string(map, "id", c.id);
        c.example = Boolean.TRUE.equals(map.get("example"));
        c.data = Boolean.TRUE.equals(map.get("data"));
        c.hasExpected = !Boolean.FALSE.equals(map.get("hasExpected"));
        c.language = string(map, "language", "JAVA");
        c.provenance = string(map, "provenance", "");
        if (!Arrays.asList("JAVA", "KOTLIN").contains(c.language))
            throw new IllegalArgumentException("Language / lenguaje");
        return c;
    }

    public static void putFields(Map<String, Object> map, Session s) {
        map.put("statement", s.statement);
        map.put("constraints", s.constraints);
        map.put("origin", s.origin);
        if (s.signature != null) map.put("signature", s.signature.toMap());
    }

    public static void readFields(Map<?, ?> map, Session s) {
        s.statement = string(map, "statement", "");
        s.constraints = string(map, "constraints", "");
        s.origin = string(map, "origin", "");
        s.notes = string(map, "notes", "");
        if (map.get("signature") != null) s.signature = ProblemSignature.fromMap((Map<?, ?>) map.get("signature"));
    }

    public static String exportProblem(Session s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("formatVersion", 1);
        map.put("title", s.getName());
        map.put("method", s.getMethod());
        map.put("language", s.getLanguage());
        putFields(map, s);
        List<Object> examples = new ArrayList<>();
        for (TestCase c : s.getCases()) {
            if (c.example) {
                Map<String, Object> example = caseMap(c);
                example.remove("id");
                example.remove("provenance");
                examples.add(example);
            }
        }
        map.put("examples", examples);
        return Json.write(map);
    }

    public static Session importProblem(String text) {
        Map<?, ?> map = (Map<?, ?>) Json.parse(text);
        if (!(map.get("formatVersion") instanceof Number)
                || ((Number) map.get("formatVersion")).doubleValue() != 1)
            throw new IllegalArgumentException("Unsupported format / formato incompatible");
        Session s = Session.blank(required(map, "title"));
        if (s.getName().trim().isEmpty()) throw new IllegalArgumentException("Title / título");
        s.setMethod(string(map, "method", ""));
        s.setLanguage(string(map, "language", "JAVA"));
        if (!Arrays.asList("JAVA", "KOTLIN").contains(s.getLanguage()))
            throw new IllegalArgumentException("Language / lenguaje");
        readFields(map, s);
        s.notes = "";
        for (Object value : (List<?>) map.get("examples")) {
            TestCase c = readCase((Map<?, ?>) value);
            c.id = UUID.randomUUID().toString();
            c.example = true;
            c.signature = s.signature;
            if (c.data) codebench.engine.TypedData.validate(c);
            s.getCases().add(c);
        }
        return s;
    }

    public static String canonicalLeetCode(String text) {
        URI uri = URI.create(text.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !"leetcode.com".equalsIgnoreCase(uri.getHost()) || uri.getUserInfo() != null)
            throw new IllegalArgumentException("HTTPS LeetCode problem URL / enlace de problema");
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
                "^/problems/([a-z0-9-]+)(?:/description)?/?$").matcher(uri.getPath());
        if (!matcher.matches()) throw new IllegalArgumentException("Problem URL / enlace de problema");
        return "https://leetcode.com/problems/" + matcher.group(1) + "/";
    }

    public static void write(Path path, String text) throws IOException {
        Path target = path.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".codebench-", ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Motivo por el que una ficha remota no se pudo cargar. El mensaje es el dato técnico. */
    public static final class FetchException extends RuntimeException {
        public enum Reason { NETWORK, HTTP, HTML, INCOMPATIBLE, INVALID }

        private final Reason reason;

        FetchException(Reason reason, String detail) {
            super(detail == null ? "" : detail);
            this.reason = reason;
        }

        public Reason getReason() {
            return reason;
        }
    }

    /**
     * Descarga una ficha de intercambio sin bloquear. Solo lee la respuesta: no escribe en disco
     * ni ejecuta nada. Cancelar el futuro abandona la espera; el resultado tardío se descarta.
     */
    public static CompletableFuture<Session> fetchAsync(HttpClient client, URI uri) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .GET()
                .build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new FetchException(FetchException.Reason.HTTP, String.valueOf(response.statusCode()));
                    }
                    String type = response.headers().firstValue("Content-Type").orElse("");
                    String body = response.body();
                    if (type.contains("text/html") || body.trim().startsWith("<")) {
                        throw new FetchException(FetchException.Reason.HTML, "");
                    }
                    try {
                        return importProblem(body);
                    } catch (RuntimeException ex) {
                        String message = ex.getMessage() == null ? "" : ex.getMessage();
                        FetchException.Reason reason = message.contains("formato incompatible")
                                ? FetchException.Reason.INCOMPATIBLE : FetchException.Reason.INVALID;
                        throw new FetchException(reason, message);
                    }
                })
                .handle((session, error) -> {
                    if (error == null) {
                        return session;
                    }
                    Throwable cause = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause() : error;
                    if (cause instanceof FetchException) {
                        throw (FetchException) cause;
                    }
                    throw new FetchException(FetchException.Reason.NETWORK,
                            cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
                });
    }

    private static String required(Map<?, ?> map, String key) {
        if (!(map.get(key) instanceof String)) throw new IllegalArgumentException(key);
        return (String) map.get(key);
    }

    private static String string(Map<?, ?> map, String key, String fallback) {
        return map.get(key) == null ? fallback : required(map, key);
    }
}
