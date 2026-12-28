package codebench.engine;

/** Lenguaje de la solución. Cada uno tiene su extensión y su manera de compilar. */
public enum Language {
    JAVA("Java", ".java"),
    KOTLIN("Kotlin", ".kt");

    private final String label;
    private final String extension;

    Language(String label, String extension) {
        this.label = label;
        this.extension = extension;
    }

    public String getExtension() {
        return extension;
    }

    /** Nombre que se muestra en la interfaz. */
    @Override
    public String toString() {
        return label;
    }

    /** Lenguaje a partir del nombre guardado; Java si no se reconoce. */
    public static Language fromName(String name) {
        for (Language l : values()) {
            if (l.name().equalsIgnoreCase(name)) {
                return l;
            }
        }
        return JAVA;
    }
}
