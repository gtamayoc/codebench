package codebench.storage;

import codebench.engine.TestCase;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Guarda las sesiones en JSON dentro de la carpeta de datos (workspace\sessions\) y el
 * estado de la aplicación (workspace\state.json). Las escrituras usan un archivo temporal
 * y luego lo reemplazan, para no dejar un JSON a medias si la app se cierra durante el guardado.
 */
public final class SessionStore {

    /** Estado de la última sesión: si la app se cerró bien y cuál era la sesión abierta. */
    public static final class State {
        private final boolean cleanExit;
        private final String lastSessionId;

        public State(boolean cleanExit, String lastSessionId) {
            this.cleanExit = cleanExit;
            this.lastSessionId = lastSessionId;
        }

        public boolean isCleanExit() {
            return cleanExit;
        }

        public String getLastSessionId() {
            return lastSessionId;
        }
    }

    private final Path sessionsDir;
    private final Path statePath;

    public SessionStore(Path root) {
        this.sessionsDir = root.resolve("sessions");
        this.statePath = root.resolve("state.json");
    }

    /** Sesiones guardadas, de la más reciente a la más antigua. Las dañadas se omiten y se registran. */
    public List<Session> list() {
        List<Session> sessions = new ArrayList<>();
        if (!Files.isDirectory(sessionsDir)) {
            return sessions;
        }
        try (Stream<Path> files = Files.list(sessionsDir)) {
            List<Path> jsonFiles = files.filter(p -> p.toString().endsWith(".json"))
                    .collect(Collectors.toList());
            for (Path file : jsonFiles) {
                Session s = readSession(file);
                if (s != null) {
                    sessions.add(s);
                }
            }
        } catch (IOException e) {
            AppLog.error("No se pudo listar las sesiones", e);
        }
        sessions.sort(Comparator.comparingLong(Session::getUpdatedAt).reversed());
        return sessions;
    }

    public Session load(String id) {
        if (id == null) {
            return null;
        }
        Path file = sessionsDir.resolve(id + ".json");
        return Files.isRegularFile(file) ? readSession(file) : null;
    }

    /** Guarda la sesión. Devuelve false si no se pudo, y lo registra. */
    public boolean save(Session session) {
        try {
            Files.createDirectories(sessionsDir);
            writeAtomically(sessionsDir.resolve(session.getId() + ".json"), Json.write(toMap(session)));
            return true;
        } catch (IOException e) {
            AppLog.error("No se pudo guardar la sesión " + session.getId(), e);
            return false;
        }
    }

    public void delete(String id) {
        try {
            Files.deleteIfExists(sessionsDir.resolve(id + ".json"));
        } catch (IOException e) {
            AppLog.error("No se pudo borrar la sesión " + id, e);
        }
    }

    public State readState() {
        if (!Files.isRegularFile(statePath)) {
            return new State(true, null);
        }
        try {
            Map<?, ?> map = (Map<?, ?>) Json.parse(read(statePath));
            return new State(Boolean.TRUE.equals(map.get("cleanExit")), (String) map.get("lastSessionId"));
        } catch (RuntimeException | IOException e) {
            AppLog.error("Estado de la aplicación no válido; se ignora", e);
            return new State(true, null);
        }
    }

    public void writeState(boolean cleanExit, String lastSessionId) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("cleanExit", cleanExit);
        map.put("lastSessionId", lastSessionId);
        try {
            Files.createDirectories(statePath.getParent());
            writeAtomically(statePath, Json.write(map));
        } catch (IOException e) {
            AppLog.error("No se pudo guardar el estado de la aplicación", e);
        }
    }

    private Session readSession(Path file) {
        try {
            return fromMap((Map<?, ?>) Json.parse(read(file)));
        } catch (RuntimeException | IOException e) {
            AppLog.error("Sesión dañada, se omite: " + file.getFileName(), e);
            return null;
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, content.getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Map<String, Object> toMap(Session s) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", s.getId());
        map.put("name", s.getName());
        map.put("method", s.getMethod());
        map.put("code", s.getCode());
        map.put("createdAt", s.getCreatedAt());
        map.put("updatedAt", s.getUpdatedAt());
        map.put("language", s.getLanguage());
        map.put("jdkHome", s.getJdkHome());
        ProblemFiles.putFields(map, s);
        map.put("notes", s.notes);
        List<Object> cases = new ArrayList<>();
        for (TestCase c : s.getCases()) {
            cases.add(ProblemFiles.caseMap(c));
        }
        map.put("cases", cases);
        List<Object> versions = new ArrayList<>();
        for (Session.Version v : s.getVersions()) {
            Map<String, Object> vm = new LinkedHashMap<>();
            vm.put("name", v.getName());
            vm.put("savedAt", v.getSavedAt());
            vm.put("code", v.getCode());
            versions.add(vm);
        }
        map.put("versions", versions);
        return map;
    }

    private static Session fromMap(Map<?, ?> map) {
        Session s = new Session((String) map.get("id"), (String) map.get("name"),
                (String) map.get("method"), (String) map.get("code"),
                ((Number) map.get("createdAt")).longValue(), ((Number) map.get("updatedAt")).longValue());
        s.setLanguage((String) map.get("language"));
        s.setJdkHome((String) map.get("jdkHome"));
        ProblemFiles.readFields(map, s);
        for (Object o : (List<?>) map.get("cases")) {
            Map<?, ?> cm = (Map<?, ?>) o;
            TestCase c = ProblemFiles.readCase(cm);
            c.signature = s.signature;
            s.getCases().add(c);
        }
        for (Object o : (List<?>) map.get("versions")) {
            Map<?, ?> vm = (Map<?, ?>) o;
            s.getVersions().add(new Session.Version((String) vm.get("name"),
                    ((Number) vm.get("savedAt")).longValue(), (String) vm.get("code")));
        }
        return s;
    }
}
