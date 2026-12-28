package codebench.notes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convierte Markdown en el HTML que muestra la Vista previa de las notas.
 *
 * <p>Genera solo el contenido del {@code body}: sin estilos, sin imágenes y sin HTML del usuario,
 * que siempre se escapa. Las casillas salen como {@code <a href="task:N">[ ]</a>} o
 * {@code <a href="task:N">[x]</a>}, donde N es el número de línea del texto original, desde 0.
 * CRLF y LF cuentan como un solo salto de línea.
 *
 * <p>No usa Swing ni AWT, así que se puede probar sin interfaz.
 */
public final class Markdown {

    private static final int MAX_QUOTE_DEPTH = 16;

    private static final Pattern HEADING = Pattern.compile("^\\s*(#{1,6})(?:\\s+(.*))?$");
    private static final Pattern RULE = Pattern.compile("^\\s*-{3,}\\s*$");
    private static final Pattern FENCE = Pattern.compile("^\\s*```.*$");
    private static final Pattern FENCE_END = Pattern.compile("^\\s*```\\s*$");
    private static final Pattern QUOTE = Pattern.compile("^\\s*>\\s?(.*)$");
    private static final Pattern ITEM = Pattern.compile("^(\\s*)([-*]|\\d+\\.)\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])\\](?:\\s+(.*))?$");
    private static final Pattern CELL_RULE = Pattern.compile(":?-+:?");

    private Markdown() {
    }

    /**
     * Convierte {@code source} en HTML. El Markdown incompleto se muestra como texto.
     *
     * @param source texto de la nota; no puede ser {@code null}
     * @return contenido HTML, o una cadena vacía si la nota no tiene contenido
     */
    public static String toHtml(String source) {
        Objects.requireNonNull(source, "source");
        String[] raw = source.replace("\r", "").split("\n", -1);
        List<Line> lines = new ArrayList<>(raw.length);
        for (int i = 0; i < raw.length; i++) {
            lines.add(new Line(raw[i], i));
        }
        return blocks(lines, 0);
    }

    /**
     * Posición, en {@code source}, del carácter de la casilla de la línea {@code line} (desde 0): la letra
     * entre corchetes de «[ ]» o «[x]». Cuenta las líneas y los prefijos de cita igual que {@link #toHtml}.
     * Pensado para los enlaces {@code task:N} que genera {@code toHtml}; no comprueba si la línea está
     * dentro de un bloque de código.
     *
     * @param source texto de la nota; no puede ser {@code null}
     * @param line número de línea del texto original, desde 0
     * @return posición del carácter de la casilla, o -1 si la línea no tiene una casilla de lista
     */
    public static int taskBoxOffset(String source, int line) {
        Objects.requireNonNull(source, "source");
        int start = 0;
        for (int i = 0; i < line; i++) {
            int newline = source.indexOf('\n', start);
            if (newline < 0) {
                return -1;
            }
            start = newline + 1;
        }
        int end = source.indexOf('\n', start);
        if (end < 0) {
            end = source.length();
        }
        // Como toHtml, ignora los retornos de carro: rawAt[k] es la posición en source del carácter k sin ellos.
        StringBuilder plain = new StringBuilder();
        List<Integer> rawAt = new ArrayList<>();
        for (int k = start; k < end; k++) {
            if (source.charAt(k) != '\r') {
                plain.append(source.charAt(k));
                rawAt.add(k);
            }
        }
        String text = plain.toString();
        int offset = 0;
        Matcher quote = QUOTE.matcher(text);
        while (quote.matches()) {
            offset += quote.start(1);
            text = quote.group(1);
            quote = QUOTE.matcher(text);
        }
        Matcher item = ITEM.matcher(text);
        if (!item.matches()) {
            return -1;
        }
        Matcher task = TASK.matcher(item.group(3));
        if (!task.matches()) {
            return -1;
        }
        return rawAt.get(offset + item.start(3) + task.start(1));
    }

    private static String blocks(List<Line> lines, int depth) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < lines.size()) {
            String text = lines.get(i).text;
            Matcher heading = HEADING.matcher(text);
            if (text.isBlank()) {
                i++;
            } else if (FENCE.matcher(text).matches()) {
                i = codeBlock(lines, i, out);
            } else if (heading.matches()) {
                String title = heading.group(2) == null ? "" : heading.group(2).trim();
                String tag = "h" + heading.group(1).length();
                out.append('<').append(tag).append('>').append(inline(title))
                        .append("</").append(tag).append(">\n");
                i++;
            } else if (RULE.matcher(text).matches()) {
                out.append("<hr>\n");
                i++;
            } else if (QUOTE.matcher(text).matches()) {
                i = quote(lines, i, out, depth);
            } else if (ITEM.matcher(text).matches()) {
                i = list(lines, i, out);
            } else if (isTableStart(lines, i)) {
                i = table(lines, i, out);
            } else {
                i = paragraph(lines, i, out);
            }
        }
        return out.toString();
    }

    private static int codeBlock(List<Line> lines, int start, StringBuilder out) {
        StringBuilder code = new StringBuilder();
        int j = start + 1;
        while (j < lines.size() && !FENCE_END.matcher(lines.get(j).text).matches()) {
            if (j > start + 1) {
                code.append('\n');
            }
            code.append(lines.get(j).text);
            j++;
        }
        out.append("<pre><code>").append(escape(code.toString())).append("</code></pre>\n");
        return j + 1; // salta la línea de cierre; sin cierre, el bloque llega hasta el final
    }

    private static int quote(List<Line> lines, int start, StringBuilder out, int depth) {
        if (depth >= MAX_QUOTE_DEPTH) {
            return paragraph(lines, start, out); // demasiado anidada: se muestra como texto
        }
        List<Line> inner = new ArrayList<>();
        int j = start;
        while (j < lines.size()) {
            Matcher quoted = QUOTE.matcher(lines.get(j).text);
            if (!quoted.matches()) {
                break;
            }
            inner.add(new Line(quoted.group(1), lines.get(j).number));
            j++;
        }
        out.append("<blockquote>\n").append(blocks(inner, depth + 1)).append("</blockquote>\n");
        return j;
    }

    private static int list(List<Line> lines, int start, StringBuilder out) {
        Deque<ListLevel> open = new ArrayDeque<>();
        int j = start;
        while (j < lines.size()) {
            String text = lines.get(j).text;
            if (text.isBlank()) {
                // Una línea en blanco solo continúa la lista si el texto siguiente es otro elemento.
                int next = j + 1;
                while (next < lines.size() && lines.get(next).text.isBlank()) {
                    next++;
                }
                if (next < lines.size() && ITEM.matcher(lines.get(next).text).matches()) {
                    j = next;
                    continue;
                }
                break;
            }
            Matcher item = ITEM.matcher(text);
            if (!item.matches()) {
                break;
            }
            String tag = item.group(2).endsWith(".") ? "ol" : "ul";
            int indent = width(item.group(1));
            while (!open.isEmpty() && open.peek().indent > indent) {
                closeLevel(open.pop(), out);
            }
            if (!open.isEmpty() && open.peek().indent == indent) {
                if (open.peek().tag.equals(tag)) {
                    out.append("</li>\n");
                } else {
                    closeLevel(open.pop(), out);
                }
            }
            if (open.isEmpty() || open.peek().indent < indent) {
                out.append('<').append(tag).append(">\n");
                open.push(new ListLevel(indent, tag));
            }
            out.append("<li>").append(listItem(item.group(3), lines.get(j).number)).append('\n');
            j++;
        }
        while (!open.isEmpty()) {
            closeLevel(open.pop(), out);
        }
        return j;
    }

    private static String listItem(String content, int number) {
        Matcher task = TASK.matcher(content);
        if (!task.matches()) {
            return inline(content);
        }
        String box = " ".equals(task.group(1)) ? "[ ]" : "[x]";
        String rest = task.group(2) == null ? "" : task.group(2);
        String label = "<a href=\"task:" + number + "\">" + box + "</a>";
        return rest.isEmpty() ? label : label + " " + inline(rest);
    }

    private static void closeLevel(ListLevel level, StringBuilder out) {
        out.append("</li></").append(level.tag).append(">\n");
    }

    private static int width(String indentation) {
        int width = 0;
        for (int k = 0; k < indentation.length(); k++) {
            width += indentation.charAt(k) == '\t' ? 4 : 1;
        }
        return width;
    }

    private static boolean isTableStart(List<Line> lines, int i) {
        if (i + 1 >= lines.size()) {
            return false;
        }
        String header = lines.get(i).text;
        String delimiter = lines.get(i + 1).text;
        if (!header.contains("|") || !delimiter.contains("|")) {
            return false;
        }
        List<String> rules = cells(delimiter);
        if (rules.size() != cells(header).size()) {
            return false;
        }
        for (String rule : rules) {
            if (!CELL_RULE.matcher(rule).matches()) {
                return false;
            }
        }
        return true;
    }

    private static int table(List<Line> lines, int start, StringBuilder out) {
        List<String> head = cells(lines.get(start).text);
        out.append("<table><tr>");
        for (String cell : head) {
            out.append("<th>").append(inline(cell)).append("</th>");
        }
        out.append("</tr>");
        int j = start + 2;
        while (j < lines.size() && !lines.get(j).text.isBlank() && lines.get(j).text.contains("|")) {
            List<String> row = cells(lines.get(j).text);
            out.append("<tr>");
            for (int k = 0; k < head.size(); k++) {
                out.append("<td>").append(inline(k < row.size() ? row.get(k) : "")).append("</td>");
            }
            out.append("</tr>");
            j++;
        }
        out.append("</table>\n");
        return j;
    }

    private static List<String> cells(String row) {
        String s = row.trim();
        if (s.startsWith("|")) {
            s = s.substring(1);
        }
        if (s.endsWith("|")) {
            s = s.substring(0, s.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : s.split("\\|", -1)) {
            cells.add(cell.trim());
        }
        return cells;
    }

    private static int paragraph(List<Line> lines, int start, StringBuilder out) {
        StringBuilder text = new StringBuilder(lines.get(start).text);
        int j = start + 1;
        while (j < lines.size() && !startsBlock(lines, j)) {
            text.append('\n').append(lines.get(j).text);
            j++;
        }
        out.append("<p>").append(inline(text.toString())).append("</p>\n");
        return j;
    }

    private static boolean startsBlock(List<Line> lines, int j) {
        String text = lines.get(j).text;
        return text.isBlank()
                || FENCE.matcher(text).matches()
                || HEADING.matcher(text).matches()
                || RULE.matcher(text).matches()
                || QUOTE.matcher(text).matches()
                || ITEM.matcher(text).matches()
                || isTableStart(lines, j);
    }

    private static String inline(String s) {
        StringBuilder out = new StringBuilder(s.length() + 16);
        int i = 0;
        while (i < s.length()) {
            int next = inlineToken(s, i, out);
            if (next > i) {
                i = next;
            } else {
                appendEscaped(out, s.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    /** Escribe el elemento que empieza en {@code i} y devuelve la posición siguiente, o {@code i} si no hay ninguno. */
    private static int inlineToken(String s, int i, StringBuilder out) {
        char c = s.charAt(i);
        if (c == '`') {
            int close = s.indexOf('`', i + 1);
            if (close > i + 1) {
                out.append("<code>").append(escape(s.substring(i + 1, close))).append("</code>");
                return close + 1;
            }
        } else if (c == '[') {
            return link(s, i, out);
        } else if (s.startsWith("**", i)) {
            int close = s.indexOf("**", i + 2);
            if (close > i + 2) {
                wrap(out, "b", s.substring(i + 2, close));
                return close + 2;
            }
        } else if (s.startsWith("~~", i)) {
            int close = s.indexOf("~~", i + 2);
            if (close > i + 2) {
                wrap(out, "s", s.substring(i + 2, close));
                return close + 2;
            }
        } else if (c == '*' && i + 1 < s.length() && !Character.isWhitespace(s.charAt(i + 1))) {
            int close = italicClose(s, i + 2);
            if (close > 0) {
                wrap(out, "i", s.substring(i + 1, close));
                return close + 1;
            }
        }
        return i;
    }

    private static int link(String s, int i, StringBuilder out) {
        int labelEnd = s.indexOf(']', i + 1);
        if (labelEnd < 0 || labelEnd + 1 >= s.length() || s.charAt(labelEnd + 1) != '(') {
            return i;
        }
        int urlEnd = s.indexOf(')', labelEnd + 2);
        if (urlEnd < 0) {
            return i;
        }
        String label = s.substring(i + 1, labelEnd);
        String url = s.substring(labelEnd + 2, urlEnd).trim();
        if (isWebUrl(url)) {
            out.append("<a href=\"").append(escape(url)).append("\">").append(inline(label)).append("</a>");
        } else {
            out.append(inline(label));
        }
        return urlEnd + 1;
    }

    private static boolean isWebUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private static void wrap(StringBuilder out, String tag, String content) {
        out.append('<').append(tag).append('>').append(inline(content)).append("</").append(tag).append('>');
    }

    /** Busca el {@code *} que cierra la cursiva: no pegado a otro asterisco ni precedido de espacio. */
    private static int italicClose(String s, int from) {
        for (int k = from; k < s.length(); k++) {
            if (s.charAt(k) == '*'
                    && s.charAt(k - 1) != '*'
                    && !Character.isWhitespace(s.charAt(k - 1))
                    && (k + 1 >= s.length() || s.charAt(k + 1) != '*')) {
                return k;
            }
        }
        return -1;
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int k = 0; k < s.length(); k++) {
            appendEscaped(out, s.charAt(k));
        }
        return out.toString();
    }

    private static void appendEscaped(StringBuilder out, char c) {
        switch (c) {
            case '&':
                out.append("&amp;");
                break;
            case '<':
                out.append("&lt;");
                break;
            case '>':
                out.append("&gt;");
                break;
            case '"':
                out.append("&quot;");
                break;
            default:
                out.append(c);
        }
    }

    /** Línea del texto original; {@code number} es su índice desde 0, también dentro de las citas. */
    private static final class Line {
        final String text;
        final int number;

        Line(String text, int number) {
            this.text = text;
            this.number = number;
        }
    }

    private static final class ListLevel {
        final int indent;
        final String tag;

        ListLevel(int indent, String tag) {
            this.indent = indent;
            this.tag = tag;
        }
    }
}
