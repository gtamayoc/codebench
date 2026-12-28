package codebench.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Config {

    private final Path file;
    private final List<Path> extraJdkFolders = new ArrayList<>();
    private String language = "es";
    private String theme = "dark";
    private int editorFontSize = 13;
    private int tabSize = 4;
    private boolean wordWrap = false;

    public Config(Path workspace) {
        this.file = workspace.resolve("config.json");
        load();
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String code) {
        this.language = "en".equals(code) ? "en" : "es";
        save();
    }

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = "light".equals(theme) ? "light" : "dark";
        save();
    }

    public int getEditorFontSize() {
        return editorFontSize;
    }

    public void setEditorFontSize(int size) {
        this.editorFontSize = Math.max(8, Math.min(32, size));
        save();
    }

    public int getTabSize() {
        return tabSize;
    }

    public void setTabSize(int size) {
        this.tabSize = Math.max(2, Math.min(8, size));
        save();
    }

    public boolean isWordWrap() {
        return wordWrap;
    }

    public void setWordWrap(boolean wrap) {
        this.wordWrap = wrap;
        save();
    }

    public List<Path> getExtraJdkFolders() {
        return new ArrayList<>(extraJdkFolders);
    }

    public void addJdkFolder(Path folder) {
        Path normalized = folder.toAbsolutePath().normalize();
        if (!extraJdkFolders.contains(normalized)) {
            extraJdkFolders.add(normalized);
            save();
        }
    }

    public void removeJdkFolder(Path folder) {
        Path normalized = folder.toAbsolutePath().normalize();
        if (extraJdkFolders.remove(normalized)) {
            save();
        }
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            Map<?, ?> map = (Map<?, ?>) Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            Object lang = map.get("language");
            if (lang instanceof String) {
                language = "en".equals(lang) ? "en" : "es";
            }
            Object t = map.get("theme");
            if (t instanceof String) {
                theme = "light".equals(t) ? "light" : "dark";
            }
            Object fs = map.get("editorFontSize");
            if (fs instanceof Number) {
                editorFontSize = Math.max(8, Math.min(32, ((Number) fs).intValue()));
            }
            Object ts = map.get("tabSize");
            if (ts instanceof Number) {
                tabSize = Math.max(2, Math.min(8, ((Number) ts).intValue()));
            }
            Object ww = map.get("wordWrap");
            if (ww instanceof Boolean) {
                wordWrap = (Boolean) ww;
            }
            Object folders = map.get("extraJdkFolders");
            if (folders instanceof List) {
                for (Object o : (List<?>) folders) {
                    extraJdkFolders.add(Paths.get(String.valueOf(o)));
                }
            }
        } catch (IOException | RuntimeException e) {
            AppLog.error("Configuración no válida; se usa la predeterminada", e);
        }
    }

    private void save() {
        Map<String, Object> map = new LinkedHashMap<>();
        List<Object> folders = new ArrayList<>();
        for (Path p : extraJdkFolders) {
            folders.add(p.toString());
        }
        map.put("language", language);
        map.put("theme", theme);
        map.put("editorFontSize", editorFontSize);
        map.put("tabSize", tabSize);
        map.put("wordWrap", wordWrap);
        map.put("extraJdkFolders", folders);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, Json.write(map).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            AppLog.error("No se pudo guardar la configuración", e);
        }
    }
}
