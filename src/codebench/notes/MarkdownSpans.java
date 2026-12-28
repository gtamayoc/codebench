package codebench.notes;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dónde está cada elemento de Markdown en el texto de una nota, para resaltarlo en la Edición. Sigue las mismas reglas
 * que {@link Markdown}, así la Edición y la Vista previa coinciden. Solo calcula rangos: no cambia el texto y no usa
 * Swing.
 *
 * <p>Los rangos pueden solaparse: un título con negrita da {@link Kind#HEADING} y {@link Kind#BOLD}. Se devuelven
 * en orden de bloque y luego de línea, así que aplicados en orden, lo de línea prevalece. El contenido de un bloque de
 * código no tiene más rangos que el propio bloque. Un bloque sin cerrar llega hasta el final del texto.
 */
public final class MarkdownSpans {

    /** Tipo de un rango. */
    public enum Kind {
        HEADING, BOLD, ITALIC, STRIKE, CODE, CODE_BLOCK, LINK, QUOTE, RULE, LIST_MARK, TASK_BOX
    }

    /** Un rango {@code [start, end)} de un tipo, en posiciones del texto original. */
    public static final class Span {
        public final int start;
        public final int end;
        public final Kind kind;

        Span(int start, int end, Kind kind) {
            this.start = start;
            this.end = end;
            this.kind = kind;
        }
    }

    /** Rangos de un tramo del texto y dónde termina: la posición desde la que el resultado ya no cambia. */
    public static final class Region {
        public final List<Span> spans;
        /** Fin del tramo (excluido): el principio de una línea, o el final del texto. */
        public final int end;

        Region(List<Span> spans, int end) {
            this.spans = spans;
            this.end = end;
        }
    }

    private static final Pattern HEADING = Pattern.compile("^\\s*(#{1,6})(?:\\s+(.*))?$");
    private static final Pattern RULE = Pattern.compile("^\\s*-{3,}\\s*$");
    private static final Pattern FENCE = Pattern.compile("^\\s*```.*$");
    private static final Pattern FENCE_END = Pattern.compile("^\\s*```\\s*$");
    private static final Pattern QUOTE = Pattern.compile("^\\s*>\\s?(.*)$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)([-*]|\\d+\\.)\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])\\](?:\\s+(.*))?$");

    private MarkdownSpans() {
    }

    /**
     * Rangos de Markdown de {@code source}. Un salto de línea CRLF cuenta como uno solo, y no forma parte de los rangos.
     *
     * @param source texto de la nota; no puede ser {@code null}
     * @return los rangos, en orden de aparición de bloque y luego de línea; vacía si no hay Markdown
     */
    public static List<Span> find(String source) {
        return find(source, 0, Integer.MAX_VALUE, newline -> false).spans;
    }

    /**
     * Rangos de Markdown desde {@code start} hasta que el resultado deja de depender de lo anterior. Sirve para volver
     * a analizar solo lo editado: {@code start} debe ser el principio de una línea que no esté dentro de un bloque de
     * código. Tras cada línea cuyo salto de línea esté en {@code minEnd} o después, si ningún bloque de código sigue
     * abierto y {@code normalAt} dice que antes tampoco lo estaba en ese salto de línea, el análisis para: el resto del
     * texto no cambió y su resultado tampoco.
     *
     * @param normalAt recibe la posición de un salto de línea y dice si, en el análisis anterior, ese salto de línea
     *                 quedaba fuera de un bloque de código
     */
    public static Region find(String source, int start, int minEnd, IntPredicate normalAt) {
        Objects.requireNonNull(source, "source");
        List<Span> spans = new ArrayList<>();
        int lineStart = start;
        int fenceStart = -1;
        while (true) {
            int newline = source.indexOf('\n', lineStart);
            int lineEnd = newline < 0 ? source.length() : newline;
            int contentEnd = lineEnd > lineStart && source.charAt(lineEnd - 1) == '\r' ? lineEnd - 1 : lineEnd;
            String content = source.substring(lineStart, contentEnd);
            if (fenceStart >= 0) {
                if (FENCE_END.matcher(content).matches()) {
                    spans.add(new Span(fenceStart, contentEnd, Kind.CODE_BLOCK));
                    fenceStart = -1;
                }
            } else if (FENCE.matcher(content).matches()) {
                fenceStart = lineStart;
            } else {
                line(source, lineStart, contentEnd, spans);
            }
            if (newline < 0) {
                break;
            }
            if (newline >= minEnd && fenceStart < 0 && normalAt.test(newline)) {
                return new Region(spans, newline + 1);
            }
            lineStart = newline + 1;
        }
        if (fenceStart >= 0) {
            spans.add(new Span(fenceStart, source.length(), Kind.CODE_BLOCK));
        }
        return new Region(spans, source.length());
    }

    /** Una línea fuera de bloques de código, en {@code [start, end)} sin el salto de línea. */
    private static void line(String source, int start, int end, List<Span> spans) {
        String content = source.substring(start, end);
        if (RULE.matcher(content).matches()) {
            spans.add(new Span(start, end, Kind.RULE));
            return;
        }
        Matcher heading = HEADING.matcher(content);
        if (heading.matches()) {
            spans.add(new Span(start, end, Kind.HEADING));
            if (heading.start(2) >= 0) {
                inline(source, start + heading.start(2), end, spans);
            }
            return;
        }
        Matcher quote = QUOTE.matcher(content);
        if (quote.matches()) {
            spans.add(new Span(start, end, Kind.QUOTE));
            inline(source, start + quote.start(1), end, spans);
            return;
        }
        Matcher item = ITEM.matcher(content);
        if (item.matches()) {
            spans.add(new Span(start + item.start(2), start + item.end(2), Kind.LIST_MARK));
            int body = start + item.start(3);
            Matcher task = TASK.matcher(item.group(3));
            if (task.matches()) {
                spans.add(new Span(body, body + 3, Kind.TASK_BOX));
                if (task.start(2) >= 0) {
                    inline(source, body + task.start(2), end, spans);
                }
            } else {
                inline(source, body, end, spans);
            }
            return;
        }
        inline(source, start, end, spans);
    }

    /** Elementos de línea dentro de {@code [from, to)}. Mismo orden de reglas que el Markdown de la Vista previa. */
    private static void inline(String s, int from, int to, List<Span> spans) {
        int i = from;
        while (i < to) {
            int next = token(s, i, to, spans);
            i = next > i ? next : i + 1;
        }
    }

    /** Añade el elemento que empieza en {@code i} y devuelve la posición siguiente, o {@code i} si no hay ninguno. */
    private static int token(String s, int i, int to, List<Span> spans) {
        char c = s.charAt(i);
        if (c == '`') {
            int close = s.indexOf('`', i + 1);
            if (close > i + 1 && close < to) {
                spans.add(new Span(i, close + 1, Kind.CODE));
                return close + 1;
            }
        } else if (c == '[') {
            int end = linkEnd(s, i, to);
            if (end > 0) {
                spans.add(new Span(i, end, Kind.LINK));
                return end;
            }
        } else if (to - i >= 2 && s.startsWith("**", i)) {
            int close = s.indexOf("**", i + 2);
            if (close > i + 2 && close + 2 <= to) {
                spans.add(new Span(i, close + 2, Kind.BOLD));
                return close + 2;
            }
        } else if (to - i >= 2 && s.startsWith("~~", i)) {
            int close = s.indexOf("~~", i + 2);
            if (close > i + 2 && close + 2 <= to) {
                spans.add(new Span(i, close + 2, Kind.STRIKE));
                return close + 2;
            }
        } else if (c == '*' && i + 1 < to && !Character.isWhitespace(s.charAt(i + 1))) {
            int close = italicClose(s, i + 2, to);
            if (close > 0) {
                spans.add(new Span(i, close + 1, Kind.ITALIC));
                return close + 1;
            }
        }
        return i;
    }

    /** Fin exclusivo de un enlace {@code [texto](url)} que empieza en {@code i}, o -1 si no lo es. */
    private static int linkEnd(String s, int i, int to) {
        int labelEnd = s.indexOf(']', i + 1);
        if (labelEnd < 0 || labelEnd + 1 >= to || s.charAt(labelEnd + 1) != '(') {
            return -1;
        }
        int urlEnd = s.indexOf(')', labelEnd + 2);
        if (urlEnd < 0 || urlEnd >= to) {
            return -1;
        }
        return urlEnd + 1;
    }

    /** El {@code *} que cierra la cursiva: no pegado a otro asterisco ni precedido de espacio. */
    private static int italicClose(String s, int from, int to) {
        for (int k = from; k < to; k++) {
            if (s.charAt(k) == '*'
                    && s.charAt(k - 1) != '*'
                    && !Character.isWhitespace(s.charAt(k - 1))
                    && (k + 1 >= to || s.charAt(k + 1) != '*')) {
                return k;
            }
        }
        return -1;
    }
}
