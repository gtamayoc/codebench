package codebench;

import codebench.storage.AppLog;
import codebench.storage.History;
import codebench.storage.OnliCodeState;
import codebench.storage.Session;
import codebench.storage.SessionStore;
import codebench.ui.LauncherWindow;
import codebench.ui.MainWindow;
import codebench.ui.OnliCodeWindow;
import codebench.ui.ProjectChooser;
import codebench.ui.SessionsDialog;
import codebench.ui.Theme;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CompletableFuture;

public final class Main {

    public static final String VERSION = "1.0.0";
    private static final Path WORKSPACE = Paths.get("workspace");

    private Main() {
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        // Un fallo no controlado en cualquier hilo deja rastro en logs/codebench.log (antes solo iba a la consola).
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            error.printStackTrace();
            AppLog.error("Excepción no controlada en " + thread.getName(), error);
        });
        SwingUtilities.invokeLater(Main::start);
    }

    static void start() {
        codebench.i18n.Texts.setLanguage(new codebench.storage.Config(WORKSPACE).getLanguage());
        Theme.install();
        showLauncher();
    }

    static void showLauncher() {
        OnliCodeState onliState = new OnliCodeState(WORKSPACE);
        LauncherWindow[] launcher = new LauncherWindow[1];
        launcher[0] = new LauncherWindow(onliState, mode -> {
            launcher[0].showOpening(mode);
            onliState.setLastMode(mode == LauncherWindow.Mode.LEET ? "leet" : "onlicode");
            onliState.save();
            // En el siguiente evento: así la tarjeta muestra "Abriendo…" antes de empezar a trabajar.
            SwingUtilities.invokeLater(() -> {
                if (mode == LauncherWindow.Mode.LEET) {
                    startLeetMode(launcher[0]);
                } else {
                    startOnliCodeMode(onliState, launcher[0]);
                }
            });
        });
        launcher[0].setVisible(true);
    }

    private static void startLeetMode(LauncherWindow launcher) {
        // Abrir SQLite la primera vez cuesta cerca de un segundo: se hace en segundo plano mientras se elige sesión.
        CompletableFuture<History> history = CompletableFuture.supplyAsync(Main::openHistory);
        SessionStore store = new SessionStore(WORKSPACE);

        SessionStore.State state = store.readState();
        Session session = state.isCleanExit() ? null : store.load(state.getLastSessionId());
        if (session == null) {
            session = SessionsDialog.choose(launcher, store);
        }
        if (session == null) {
            launcher.showReady();
            return;
        }
        MainWindow window = new MainWindow(store, history, session);
        window.setHomeAction(() -> {
            // Primero el launcher: así no queda un instante sin ninguna ventana.
            showLauncher();
            window.dispose();
        });
        window.setVisible(true);
        launcher.dispose();
    }

    /** {@code launcher} es null al volver a la lista de proyectos desde una ventana de OnliCode. */
    private static void startOnliCodeMode(OnliCodeState onliState, LauncherWindow launcher) {
        Path projectPath = ProjectChooser.choose(launcher, onliState);
        if (projectPath == null) {
            if (launcher != null) {
                launcher.showReady();
            } else {
                showLauncher();
            }
            return;
        }
        onliState.addRecentProject(projectPath.getFileName().toString(), projectPath.toString());
        onliState.save();

        OnliCodeWindow window = new OnliCodeWindow(onliState, projectPath);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                if (window.isGoHome()) {
                    SwingUtilities.invokeLater(Main::showLauncher);
                } else {
                    SwingUtilities.invokeLater(() -> startOnliCodeMode(onliState, null));
                }
            }
        });
        window.setVisible(true);
        if (launcher != null) {
            launcher.dispose();
        }
    }

    private static History openHistory() {
        try {
            Files.createDirectories(WORKSPACE);
        } catch (IOException e) {
            AppLog.error("No se pudo crear la carpeta de datos", e);
            return null;
        }
        return History.open(WORKSPACE.resolve("history.db"));
    }
}
