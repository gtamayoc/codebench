package codebench.notes;

/** Contadores de una nota sobre su texto fuente. No usa Swing. */
public final class NoteStats {

    private NoteStats() {
    }

    /** Secuencias no vacías separadas por espacios o saltos de línea. */
    public static int words(String text) {
        int words = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                inWord = false;
            } else if (!inWord) {
                inWord = true;
                words++;
            }
        }
        return words;
    }

    /** Longitud del texto fuente, con espacios y saltos de línea. */
    public static int chars(String text) {
        return text.length();
    }
}
