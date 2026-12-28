package codebench.notes;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Búsqueda de texto en una nota: coincidencias sin distinguir mayúsculas, de izquierda a derecha y sin solaparse. Solo
 * calcula posiciones y texto: no usa Swing.
 */
public final class TextSearch {

    private TextSearch() {
    }

    /** Posiciones donde empieza cada coincidencia, de izquierda a derecha. Vacía si la búsqueda está vacía. */
    public static List<Integer> starts(String text, String query) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(query, "query");
        List<Integer> starts = new ArrayList<>();
        if (query.isEmpty()) {
            return starts;
        }
        int from = 0;
        int at;
        while ((at = indexOf(text, query, from)) >= 0) {
            starts.add(at);
            from = at + query.length();
        }
        return starts;
    }

    /** La primera posición que es {@code pos} o posterior; si no hay ninguna, la primera. -1 si no hay coincidencias. */
    public static int nextFrom(List<Integer> starts, int pos) {
        if (starts.isEmpty()) {
            return -1;
        }
        for (int start : starts) {
            if (start >= pos) {
                return start;
            }
        }
        return starts.get(0);
    }

    /** La última posición anterior a {@code pos}; si no hay ninguna, la última. -1 si no hay coincidencias. */
    public static int previousBefore(List<Integer> starts, int pos) {
        if (starts.isEmpty()) {
            return -1;
        }
        for (int i = starts.size() - 1; i >= 0; i--) {
            if (starts.get(i) < pos) {
                return starts.get(i);
            }
        }
        return starts.get(starts.size() - 1);
    }

    /** Cuántas coincidencias empiezan antes de {@code pos}. */
    public static int countBefore(List<Integer> starts, int pos) {
        int count = 0;
        for (int start : starts) {
            if (start < pos) {
                count++;
            }
        }
        return count;
    }

    /** {@code text} con cada coincidencia sustituida por {@code replacement}. Sin coincidencias, el mismo texto. */
    public static String replaceAll(String text, String query, String replacement) {
        Objects.requireNonNull(replacement, "replacement");
        List<Integer> starts = starts(text, query);
        if (starts.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length() + starts.size() * replacement.length());
        int from = 0;
        for (int start : starts) {
            out.append(text, from, start).append(replacement);
            from = start + query.length();
        }
        out.append(text, from, text.length());
        return out.toString();
    }

    private static int indexOf(String text, String query, int from) {
        int last = text.length() - query.length();
        for (int i = from; i <= last; i++) {
            if (text.regionMatches(true, i, query, 0, query.length())) {
                return i;
            }
        }
        return -1;
    }
}
