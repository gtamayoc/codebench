package codebench.notes;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Acciones de la barra de formato de la Edición. Calcula el texto nuevo y la selección a partir del texto, la selección
 * y la acción. No usa Swing: la Edición aplica el resultado como un solo cambio, que se deshace con un Ctrl+Z.
 */
public final class MarkdownFormat {

    /** Acción de la barra. */
    public enum Action {
        HEADING, BOLD, ITALIC, STRIKE, INLINE_CODE, LIST, TASK, LINK, QUOTE, TABLE, CODE_BLOCK
    }

    /** Texto nuevo y selección nueva, en posiciones de ese texto. Si son iguales, es el cursor. */
    public static final class Edit {
        public final String text;
        public final int selStart;
        public final int selEnd;

        Edit(String text, int selStart, int selEnd) {
            this.text = text;
            this.selStart = selStart;
            this.selEnd = selEnd;
        }
    }

    private static final String LIST_PREFIX = "- ";
    private static final String TASK_PREFIX = "- [ ] ";
    private static final String QUOTE_PREFIX = "> ";
    private static final String LINK_URL = "https://";
    private static final String FENCE = "```";
    private static final Pattern HEADING_PREFIX = Pattern.compile("^(#{1,6})[ \\t]+");

    private MarkdownFormat() {
    }

    /**
     * Aplica una acción.
     *
     * @param text texto de la nota; no puede ser {@code null}
     * @param start inicio de la selección, o del cursor si no hay selección
     * @param end fin de la selección, o igual a {@code start}
     * @param placeholder texto que se escribe si no hay selección (negrita, enlace, celda…)
     * @return el texto nuevo y la selección nueva
     */
    public static Edit apply(Action action, String text, int start, int end, String placeholder) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(placeholder, "placeholder");
        if (start < 0 || end < 0 || start > text.length() || end > text.length()) {
            throw new IllegalArgumentException("Selección fuera del texto: " + start + ".." + end);
        }
        int from = Math.min(start, end);
        int to = Math.max(start, end);
        switch (action) {
            case BOLD:
                return wrap(text, from, to, "**", placeholder);
            case ITALIC:
                return wrap(text, from, to, "*", placeholder);
            case STRIKE:
                return wrap(text, from, to, "~~", placeholder);
            case INLINE_CODE:
                return wrap(text, from, to, "`", placeholder);
            case HEADING:
                return heading(text, from);
            case LIST:
                return prefixLines(text, from, to, LIST_PREFIX);
            case TASK:
                return prefixLines(text, from, to, TASK_PREFIX);
            case QUOTE:
                return prefixLines(text, from, to, QUOTE_PREFIX);
            case LINK:
                return link(text, from, to, placeholder);
            case TABLE:
                return table(text, to, placeholder);
            case CODE_BLOCK:
                return codeBlock(text, from, to, placeholder);
            default:
                throw new IllegalArgumentException("Acción sin implementar: " + action);
        }
    }

    /** Envuelve la selección con el marcador. Sin selección, inserta marcador, texto de ejemplo y marcador, y deja seleccionado el texto. */
    private static Edit wrap(String text, int from, int to, String marker, String placeholder) {
        if (from == to) {
            String out = text.substring(0, from) + marker + placeholder + marker + text.substring(from);
            int inner = from + marker.length();
            return new Edit(out, inner, inner + placeholder.length());
        }
        String out = text.substring(0, from) + marker + text.substring(from, to) + marker + text.substring(to);
        return new Edit(out, from + marker.length(), to + marker.length());
    }

    /** Encabezado de la línea del cursor: ninguno, #, ##, ### y vuelta a ninguno. */
    private static Edit heading(String text, int at) {
        int lineStart = text.lastIndexOf('\n', at - 1) + 1;
        int lineEnd = text.indexOf('\n', lineStart);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        String line = text.substring(lineStart, lineEnd);
        int oldPrefix = 0;
        int level = 0;
        Matcher m = HEADING_PREFIX.matcher(line);
        if (m.find()) {
            oldPrefix = m.end();
            level = m.group(1).length() <= 3 ? m.group(1).length() : 0;
        }
        int next = level == 3 ? 0 : level + 1;
        String prefix = next == 0 ? "" : "#".repeat(next) + " ";
        String out = text.substring(0, lineStart) + prefix + line.substring(oldPrefix) + text.substring(lineEnd);
        int caret = lineStart + prefix.length() + Math.max(0, at - lineStart - oldPrefix);
        return new Edit(out, caret, caret);
    }

    /**
     * Añade el prefijo a cada línea de la selección. Una línea que ya empieza por el prefijo no cambia. Sin selección,
     * afecta a la línea del cursor, y el cursor sigue en el mismo sitio del texto.
     */
    private static Edit prefixLines(String text, int from, int to, String prefix) {
        int firstStart = text.lastIndexOf('\n', from - 1) + 1;
        // Una selección que acaba justo tras un salto de línea no incluye la línea siguiente.
        int last = to > from && text.charAt(to - 1) == '\n' ? to - 1 : to;
        int lastEnd = text.indexOf('\n', last);
        if (lastEnd < 0) {
            lastEnd = text.length();
        }
        StringBuilder out = new StringBuilder(text.substring(0, firstStart));
        int pos = firstStart;
        int shift = 0;
        int caret = from;
        boolean caretSet = false;
        while (true) {
            int eol = text.indexOf('\n', pos);
            int lineEnd = eol < 0 ? text.length() : eol;
            String line = text.substring(pos, lineEnd);
            int add = line.startsWith(prefix) ? 0 : prefix.length();
            if (from == to && !caretSet && from <= lineEnd) {
                caret = from + shift + add;
                caretSet = true;
            }
            if (add > 0) {
                out.append(prefix);
            }
            out.append(line);
            shift += add;
            if (lineEnd >= lastEnd) {
                break;
            }
            out.append('\n');
            pos = lineEnd + 1;
        }
        out.append(text.substring(lastEnd));
        if (from == to) {
            return new Edit(out.toString(), caret, caret);
        }
        return new Edit(out.toString(), firstStart, lastEnd + shift);
    }

    /** [texto](https://): la selección es el texto del enlace, y queda seleccionado https:// para escribir la URL. */
    private static Edit link(String text, int from, int to, String placeholder) {
        String label = from == to ? placeholder : text.substring(from, to);
        String out = text.substring(0, from) + "[" + label + "](" + LINK_URL + ")" + text.substring(to);
        int url = from + 1 + label.length() + 2;
        return new Edit(out, url, url + LINK_URL.length());
    }

    /** Tabla de una cabecera y una fila vacía, en líneas nuevas, después de {@code at}. Selecciona la primera cabecera. */
    private static Edit table(String text, int at, String placeholder) {
        String lead = at > 0 && text.charAt(at - 1) != '\n' ? "\n" : "";
        String block = lead + "| " + placeholder + " | " + placeholder + " |\n| --- | --- |\n|  |  |\n";
        String out = text.substring(0, at) + block + text.substring(at);
        int header = at + lead.length() + 2;
        return new Edit(out, header, header + placeholder.length());
    }

    /** Bloque de código: la selección queda entre tres acentos graves. Sin selección, escribe un texto de ejemplo. */
    private static Edit codeBlock(String text, int from, int to, String placeholder) {
        String body = from == to ? placeholder : text.substring(from, to);
        String lead = from > 0 && text.charAt(from - 1) != '\n' ? "\n" : "";
        String tail = to < text.length() && text.charAt(to) != '\n' ? "\n" : "";
        String out = text.substring(0, from) + lead + FENCE + "\n" + body + "\n" + FENCE + tail + text.substring(to);
        int bodyStart = from + lead.length() + FENCE.length() + 1;
        return new Edit(out, bodyStart, bodyStart + body.length());
    }
}
