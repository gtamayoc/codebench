import codebench.storage.OnliCodeState;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Preferencias de paneles de OnliCode por proyecto: valores iniciales (solo Explorador y Editor), independencia
 * entre proyectos, persistencia, claves globales antiguas ignoradas y no reescritas, clave de proyecto normalizada
 * y tope de proyectos recordados.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" OnliCodeStateCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class OnliCodeStateCheck {

    public static void main(String[] args) throws Exception {
        Path workspace = Files.createTempDirectory("onlicode-state-");
        try {
            defaults(workspace.resolve("a"));
            independentAndPersistent(workspace.resolve("b"));
            legacyKeys(workspace.resolve("c"));
            normalizedKey(workspace.resolve("d"));
            limit(workspace.resolve("e"));
            invalidValues(workspace.resolve("f"));
            inMemory();
        } finally {
            try (Stream<Path> files = Files.walk(workspace)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        System.out.println("OK OnliCodeStateCheck");
    }

    private static void defaults(Path workspace) {
        OnliCodeState.PanelPrefs prefs = new OnliCodeState(workspace).getPanelPrefs(project("uno"));
        expect(prefs.isExplorerVisible(), "un proyecto nuevo empieza con el Explorador visible");
        expect(!prefs.isNotesVisible(), "un proyecto nuevo empieza con Notas oculta");
        expect(!prefs.isConsoleVisible(), "un proyecto nuevo empieza con la Consola oculta");
        expect(!prefs.isFormatBarVisible(), "un proyecto nuevo empieza con la barra de formato oculta");
        expect(!prefs.isShowGenerated(), "un proyecto nuevo empieza ocultando los archivos generados");
    }

    private static void independentAndPersistent(Path workspace) {
        OnliCodeState state = new OnliCodeState(workspace);
        OnliCodeState.PanelPrefs one = state.getPanelPrefs(project("uno"));
        one.setNotesVisible(true);
        one.setConsoleVisible(true);
        one.setExplorerVisible(false);
        one.setFormatBarVisible(true);
        one.setShowGenerated(true);
        OnliCodeState.PanelPrefs two = state.getPanelPrefs(project("dos"));
        expect(two.isExplorerVisible() && !two.isNotesVisible() && !two.isConsoleVisible(),
                "otro proyecto no hereda lo de uno");
        state.save();

        OnliCodeState reopened = new OnliCodeState(workspace);
        OnliCodeState.PanelPrefs again = reopened.getPanelPrefs(project("uno"));
        expect(!again.isExplorerVisible() && again.isNotesVisible() && again.isConsoleVisible()
                        && again.isFormatBarVisible() && again.isShowGenerated(),
                "un proyecto se abre tal como se cerró");
        OnliCodeState.PanelPrefs other = reopened.getPanelPrefs(project("dos"));
        expect(other.isExplorerVisible() && !other.isNotesVisible() && !other.isConsoleVisible(),
                "el otro proyecto conserva lo suyo");
        expect(reopened.getPanelPrefs(project("tres")).isExplorerVisible(), "un tercero empieza con lo inicial");
    }

    /** Las claves globales de versiones anteriores no cuentan y desaparecen al guardar. */
    private static void legacyKeys(Path workspace) throws Exception {
        Files.createDirectories(workspace);
        Path file = workspace.resolve("onlicode-state.json");
        Files.write(file, ("{\"lastMode\":\"onlicode\",\"lastProjectPath\":\"x\",\"explorerVisible\":false,"
                + "\"notesVisible\":true,\"consoleVisible\":true,\"notesLight\":true,"
                + "\"recentProjects\":[{\"name\":\"p\",\"path\":\"" + project("p").replace("\\", "\\\\") + "\"}]}")
                .getBytes(StandardCharsets.UTF_8));
        OnliCodeState state = new OnliCodeState(workspace);
        OnliCodeState.PanelPrefs prefs = state.getPanelPrefs(project("p"));
        expect(prefs.isExplorerVisible() && !prefs.isNotesVisible() && !prefs.isConsoleVisible(),
                "las claves globales antiguas se ignoran");
        expect(state.isNotesLight(), "lo demás del estado se conserva");
        state.save();
        String saved = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        expect(!saved.contains("\"explorerVisible\"") && !saved.contains("\"notesVisible\"")
                        && !saved.contains("\"consoleVisible\""),
                "las claves globales antiguas no se reescriben");
        expect(saved.contains("\"lastMode\"") && saved.contains("\"recentProjects\"") && saved.contains("\"projectPanels\""),
                "el resto de claves se escribe");
    }

    /** La misma carpeta escrita de otra forma es el mismo proyecto. */
    private static void normalizedKey(Path workspace) {
        OnliCodeState state = new OnliCodeState(workspace);
        String path = project("norm");
        state.getPanelPrefs(path).setNotesVisible(true);
        expect(state.getPanelPrefs(path + File.separator).isNotesVisible(), "con barra final es el mismo proyecto");
        expect(state.getPanelPrefs(path + File.separator + ".." + File.separator + "norm").isNotesVisible(),
                "con .. es el mismo proyecto");
        if (File.separatorChar == '\\') {
            expect(state.getPanelPrefs(path.toUpperCase()).isNotesVisible(),
                    "en Windows, las mayúsculas no distinguen proyectos");
        }
    }

    private static void limit(Path workspace) {
        OnliCodeState state = new OnliCodeState(workspace);
        for (int i = 0; i < 60; i++) {
            state.getPanelPrefs(project("p" + i)).setNotesVisible(true);
        }
        state.save();
        OnliCodeState reopened = new OnliCodeState(workspace);
        expect(reopened.getPanelPrefs(project("p59")).isNotesVisible(), "el proyecto más reciente se recuerda");
        expect(!reopened.getPanelPrefs(project("p0")).isNotesVisible(), "el más antiguo se olvida pasado el tope");
    }

    private static void invalidValues(Path workspace) throws Exception {
        Files.createDirectories(workspace);
        String key = project("raro").replace("\\", "\\\\");
        Files.write(workspace.resolve("onlicode-state.json"), ("{\"projectPanels\":{\"" + key
                + "\":{\"explorer\":\"si\",\"notes\":5,\"console\":null,\"formatBar\":[],\"showGenerated\":{}},"
                + "\"otro\":7}}").getBytes(StandardCharsets.UTF_8));
        OnliCodeState.PanelPrefs prefs = new OnliCodeState(workspace).getPanelPrefs(project("raro"));
        expect(prefs.isExplorerVisible() && !prefs.isNotesVisible() && !prefs.isConsoleVisible()
                        && !prefs.isFormatBarVisible() && !prefs.isShowGenerated(),
                "los valores de otro tipo son los iniciales");
    }

    private static void inMemory() {
        OnliCodeState state = OnliCodeState.inMemory();
        state.getPanelPrefs(project("mem")).setNotesVisible(true);
        state.save();
        expect(state.getPanelPrefs(project("mem")).isNotesVisible(), "el estado en memoria recuerda lo suyo");
    }

    private static String project(String name) {
        return new File(System.getProperty("java.io.tmpdir"), "onlicode-proyectos" + File.separator + name).getPath();
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
