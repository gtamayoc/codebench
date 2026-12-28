package codebench.storage;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class OnliCodeState {

    public static final class RecentProject {
        public final String name;
        public final String path;

        public RecentProject(String name, String path) {
            this.name = name;
            this.path = path;
        }

        public String getName() {
            return name;
        }

        public String getPath() {
            return path;
        }
    }

    /**
     * Qué paneles de OnliCode se ven en un proyecto. Cada proyecto guarda los suyos: al abrirlo por primera vez
     * empieza solo con el Explorador y el Editor, y después queda como se cerró.
     */
    public static final class PanelPrefs {
        private boolean explorerVisible = true;
        private boolean notesVisible;
        private boolean consoleVisible;
        private boolean formatBarVisible;
        private boolean showGenerated;

        public boolean isExplorerVisible() { return explorerVisible; }
        public void setExplorerVisible(boolean v) { this.explorerVisible = v; }

        public boolean isNotesVisible() { return notesVisible; }
        public void setNotesVisible(boolean v) { this.notesVisible = v; }

        public boolean isConsoleVisible() { return consoleVisible; }
        public void setConsoleVisible(boolean v) { this.consoleVisible = v; }

        /** Barra de formato de Notas. */
        public boolean isFormatBarVisible() { return formatBarVisible; }
        public void setFormatBarVisible(boolean v) { this.formatBarVisible = v; }

        /** Si el Explorador muestra los archivos que genera la ejecución (.class, __pycache__, .pyc). */
        public boolean isShowGenerated() { return showGenerated; }
        public void setShowGenerated(boolean v) { this.showGenerated = v; }
    }

    private static final int MAX_RECENT = 10;
    /** Proyectos de los que se recuerdan los paneles: los más recientes. */
    private static final int MAX_PROJECT_PANELS = 50;

    private final Path stateFile;
    private String lastProjectPath;
    private String activeFile;
    private int cursorPosition;
    private String lastMode = "leet";
    private final Map<String, PanelPrefs> projectPanels = new LinkedHashMap<>();
    private boolean notesLight;
    private String notesEditorFont;
    private String notesViewFont;
    private final List<RecentProject> recentProjects = new ArrayList<>();

    public OnliCodeState(Path workspace) {
        this.stateFile = workspace.resolve("onlicode-state.json");
        load();
    }

    private OnliCodeState() {
        this.stateFile = null;
    }

    /**
     * Estado solo en memoria, para cuando no hay estado de la aplicación (state == null): las
     * preferencias funcionan, pero {@link #save()} no escribe nada.
     */
    public static OnliCodeState inMemory() {
        return new OnliCodeState();
    }

    public String getLastProjectPath() {
        return lastProjectPath;
    }

    public void setLastProjectPath(String path) {
        this.lastProjectPath = path;
    }

    public String getActiveFile() {
        return activeFile;
    }

    public void setActiveFile(String path) {
        this.activeFile = path;
    }

    public int getCursorPosition() {
        return cursorPosition;
    }

    public void setCursorPosition(int pos) {
        this.cursorPosition = pos;
    }

    public String getLastMode() {
        return lastMode;
    }

    public void setLastMode(String mode) {
        this.lastMode = "onlicode".equals(mode) ? "onlicode" : "leet";
    }

    /**
     * Preferencias de paneles del proyecto. Si el proyecto no tiene, se crean con los valores iniciales. El objeto
     * es el guardado: los cambios entran en el estado y se escriben con {@link #save()}.
     */
    public PanelPrefs getPanelPrefs(String projectPath) {
        String key = projectKey(projectPath);
        PanelPrefs prefs = projectPanels.remove(key);
        if (prefs == null) {
            prefs = new PanelPrefs();
        }
        projectPanels.put(key, prefs);
        while (projectPanels.size() > MAX_PROJECT_PANELS) {
            projectPanels.remove(projectPanels.keySet().iterator().next());
        }
        return prefs;
    }

    /** Clave de un proyecto: su ruta normalizada, sin distinguir mayúsculas en Windows. */
    static String projectKey(String projectPath) {
        String normalized;
        try {
            normalized = Paths.get(projectPath).toAbsolutePath().normalize().toString();
        } catch (InvalidPathException e) {
            normalized = projectPath;
        }
        return File.separatorChar == '\\' ? normalized.toLowerCase(Locale.ROOT) : normalized;
    }

    public boolean isNotesLight() { return notesLight; }
    public void setNotesLight(boolean v) { this.notesLight = v; }

    public String getNotesEditorFont() { return notesEditorFont; }
    public void setNotesEditorFont(String font) { this.notesEditorFont = font; }

    public String getNotesViewFont() { return notesViewFont; }
    public void setNotesViewFont(String font) { this.notesViewFont = font; }

    public List<RecentProject> getRecentProjects() {
        return Collections.unmodifiableList(recentProjects);
    }

    public void addRecentProject(String name, String path) {
        recentProjects.removeIf(r -> r.getPath().equals(path));
        recentProjects.add(0, new RecentProject(name, path));
        while (recentProjects.size() > MAX_RECENT) {
            recentProjects.remove(recentProjects.size() - 1);
        }
    }

    public void save() {
        if (stateFile == null) {
            return; // estado solo en memoria
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lastMode", lastMode);
        map.put("lastProjectPath", lastProjectPath);
        map.put("activeFile", activeFile);
        map.put("cursorPosition", (long) cursorPosition);
        map.put("notesLight", notesLight);
        map.put("notesEditorFont", notesEditorFont);
        map.put("notesViewFont", notesViewFont);
        List<Object> recent = new ArrayList<>();
        for (RecentProject rp : recentProjects) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", rp.getName());
            entry.put("path", rp.getPath());
            recent.add(entry);
        }
        map.put("recentProjects", recent);
        Map<String, Object> panels = new LinkedHashMap<>();
        for (Map.Entry<String, PanelPrefs> entry : projectPanels.entrySet()) {
            PanelPrefs prefs = entry.getValue();
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("explorer", prefs.explorerVisible);
            value.put("notes", prefs.notesVisible);
            value.put("console", prefs.consoleVisible);
            value.put("formatBar", prefs.formatBarVisible);
            value.put("showGenerated", prefs.showGenerated);
            panels.put(entry.getKey(), value);
        }
        map.put("projectPanels", panels);
        try {
            Files.createDirectories(stateFile.getParent());
            Path tmp = stateFile.resolveSibling(stateFile.getFileName() + ".tmp");
            Files.write(tmp, Json.write(map).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            AppLog.error("No se pudo guardar el estado de OnliCode", e);
        }
    }

    /** Valor de texto, o null si la clave falta o tiene otro tipo: se ignora sin afectar al resto. */
    private static String textOrNull(Object value) {
        return value instanceof String ? (String) value : null;
    }

    /** Un valor ausente o de otro tipo es el valor inicial de ese panel. */
    private static PanelPrefs readPanelPrefs(Map<?, ?> value) {
        PanelPrefs prefs = new PanelPrefs();
        prefs.explorerVisible = !Boolean.FALSE.equals(value.get("explorer"));
        prefs.notesVisible = Boolean.TRUE.equals(value.get("notes"));
        prefs.consoleVisible = Boolean.TRUE.equals(value.get("console"));
        prefs.formatBarVisible = Boolean.TRUE.equals(value.get("formatBar"));
        prefs.showGenerated = Boolean.TRUE.equals(value.get("showGenerated"));
        return prefs;
    }

    private void load() {
        if (!Files.isRegularFile(stateFile)) {
            return;
        }
        try {
            String text = new String(Files.readAllBytes(stateFile), StandardCharsets.UTF_8);
            Map<?, ?> map = (Map<?, ?>) Json.parse(text);
            lastMode = map.containsKey("lastMode") ? String.valueOf(map.get("lastMode")) : "leet";
            lastProjectPath = (String) map.get("lastProjectPath");
            activeFile = (String) map.get("activeFile");
            Object cp = map.get("cursorPosition");
            cursorPosition = cp instanceof Number ? ((Number) cp).intValue() : 0;
            // Las claves globales explorerVisible, notesVisible y consoleVisible de versiones anteriores se ignoran:
            // cada proyecto empieza solo con el Explorador y el Editor, y se reescriben sin ellas.
            notesLight = Boolean.TRUE.equals(map.get("notesLight"));
            notesEditorFont = textOrNull(map.get("notesEditorFont"));
            notesViewFont = textOrNull(map.get("notesViewFont"));
            Object panels = map.get("projectPanels");
            if (panels instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) panels).entrySet()) {
                    if (entry.getKey() instanceof String && entry.getValue() instanceof Map) {
                        projectPanels.put((String) entry.getKey(), readPanelPrefs((Map<?, ?>) entry.getValue()));
                    }
                }
            }
            Object rList = map.get("recentProjects");
            if (rList instanceof List) {
                for (Object o : (List<?>) rList) {
                    if (o instanceof Map) {
                        Map<?, ?> entry = (Map<?, ?>) o;
                        String name = (String) entry.get("name");
                        String path = (String) entry.get("path");
                        if (name != null && path != null) {
                            recentProjects.add(new RecentProject(name, path));
                        }
                    }
                }
            }
        } catch (RuntimeException | IOException e) {
            AppLog.error("Estado de OnliCode no válido; se ignora", e);
        }
    }
}
