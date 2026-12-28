package codebench.help;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Búsqueda en la ayuda. Ignora mayúsculas y acentos. Una página aparece si contiene todas las
 * palabras escritas; las coincidencias en el título puntúan más y van primero.
 */
public final class HelpSearch {

    /** Longitud máxima del fragmento de texto que se muestra junto al título. */
    private static final int SNIPPET_LENGTH = 140;
    private static final int CONTEXT_BEFORE = 50;

    /** Una página encontrada, con un fragmento del texto alrededor de la primera coincidencia. */
    public static final class Hit {
        private final HelpBook.Topic topic;
        private final String snippet;
        private final int score;

        Hit(HelpBook.Topic topic, String snippet, int score) {
            this.topic = topic;
            this.snippet = snippet;
            this.score = score;
        }

        public HelpBook.Topic getTopic() {
            return topic;
        }

        public String getSnippet() {
            return snippet;
        }

        public int getScore() {
            return score;
        }
    }

    private HelpSearch() {
    }

    /** Coincidencias ordenadas por relevancia. Consulta vacía: ninguna. */
    public static List<Hit> search(List<HelpBook.Topic> topics, String query) {
        List<String> words = words(query);
        List<Hit> hits = new ArrayList<>();
        if (words.isEmpty()) {
            return hits;
        }
        for (HelpBook.Topic topic : topics) {
            String title = fold(topic.getTitle());
            String body = fold(topic.getText());
            int score = 0;
            int firstPosition = -1;
            boolean allWords = true;
            for (String word : words) {
                int inTitle = count(title, word);
                int inBody = count(body, word);
                if (inTitle + inBody == 0) {
                    allWords = false;
                    break;
                }
                score += inTitle * 5 + Math.min(inBody, 20);
                if (firstPosition < 0 && inBody > 0) {
                    firstPosition = body.indexOf(word);
                }
            }
            if (allWords) {
                hits.add(new Hit(topic, snippet(topic.getText(), firstPosition), score));
            }
        }
        // Sort estable: a igual puntuación, se mantiene el orden de los temas.
        hits.sort((a, b) -> Integer.compare(b.getScore(), a.getScore()));
        return hits;
    }

    /** Palabras de la consulta, sin acentos y en minúsculas. */
    static List<String> words(String query) {
        List<String> words = new ArrayList<>();
        if (query == null) {
            return words;
        }
        for (String part : Arrays.asList(fold(query).trim().split("\\s+"))) {
            if (!part.isEmpty()) {
                words.add(part);
            }
        }
        return words;
    }

    /**
     * Minúsculas sin acentos, carácter a carácter: el resultado tiene la misma longitud que el original,
     * así que una posición en el texto plegado sirve también para el texto original.
     */
    static String fold(String text) {
        StringBuilder folded = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String base = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            char out = base.isEmpty() ? c : base.charAt(0);
            folded.append(Character.toLowerCase(out));
        }
        return folded.toString();
    }

    private static int count(String haystack, String word) {
        int count = 0;
        int index = haystack.indexOf(word);
        while (index >= 0) {
            count++;
            index = haystack.indexOf(word, index + word.length());
        }
        return count;
    }

    /** Fragmento del texto original alrededor de la posición indicada. */
    private static String snippet(String text, int position) {
        int start = position < 0 ? 0 : Math.max(0, position - CONTEXT_BEFORE);
        int end = Math.min(text.length(), start + SNIPPET_LENGTH);
        String piece = text.substring(start, end).trim();
        return (start > 0 ? "… " : "") + piece + (end < text.length() ? " …" : "");
    }
}
