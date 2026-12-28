package codebench.engine;

public enum OnliCodeLang {

    JAVA("Java", ".java", true),
    PYTHON("Python", ".py", false);

    private final String label;
    private final String extension;
    private final boolean compiled;

    OnliCodeLang(String label, String extension, boolean compiled) {
        this.label = label;
        this.extension = extension;
        this.compiled = compiled;
    }

    public String getLabel() {
        return label;
    }

    public String getExtension() {
        return extension;
    }

    public boolean isCompiled() {
        return compiled;
    }

    public static OnliCodeLang fromFileName(String fileName) {
        if (fileName == null) {
            return null;
        }
        String lower = fileName.toLowerCase();
        for (OnliCodeLang lang : values()) {
            if (lower.endsWith(lang.extension)) {
                return lang;
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return label;
    }
}
