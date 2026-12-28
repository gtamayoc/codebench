import codebench.storage.Config;
import codebench.storage.OnliCodeState;
import codebench.storage.Session;
import codebench.storage.SessionStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

/** Abre un workspace con el almacenamiento de la app Java. Sale con 1 si alguna sesión no se lee. Lo usa e2e.ps1. */
public final class ReadWorkspace {
    public static void main(String[] args) throws Exception {
        Path workspace = Paths.get(args[0]);
        SessionStore store = new SessionStore(workspace);
        List<Session> sessions = store.list();
        long files;
        try (Stream<Path> entries = Files.list(workspace.resolve("sessions"))) {
            files = entries.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")
                    && !p.getFileName().toString().equals("state.json")).count();
        }
        new Config(workspace);
        new OnliCodeState(workspace);
        store.readState();
        System.out.println("Java lee " + sessions.size() + " de " + files + " sesiones");
        System.exit(sessions.size() == files ? 0 : 1);
    }
}
