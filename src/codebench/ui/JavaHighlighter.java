package codebench.ui;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resaltado de sintaxis Java para el editor.
 * Reconoce comentarios, cadenas, caracteres, anotaciones, números, palabras clave y tipos.
 * Es léxico (no analiza el programa), así que no marca errores: eso es de la fase 10.
 */
public final class JavaHighlighter {

    private static final String KEYWORDS = "abstract|assert|boolean|break|byte|case|catch|char|class|const"
            + "|continue|default|do|double|else|enum|extends|final|finally|float|for|goto|if|implements"
            + "|import|instanceof|int|interface|long|native|new|package|private|protected|public|return"
            + "|short|static|strictfp|super|switch|synchronized|this|throw|throws|transient|try|void"
            + "|volatile|while|var|record|yield|true|false|null";

    /** Palabras clave de Kotlin (duras y modificadores frecuentes). */
    private static final String KOTLIN_KEYWORDS = "as|break|class|continue|do|else|false|for|fun|if|in|interface"
            + "|is|null|object|package|return|super|this|throw|true|try|typealias|val|var|when|while"
            + "|by|catch|constructor|finally|import|init|get|set|where"
            + "|abstract|companion|const|data|enum|external|final|inline|inner|internal|lateinit"
            + "|open|operator|out|override|private|protected|public|sealed|suspend|tailrec|vararg";

    private static final Pattern JAVA_TOKENS = Pattern.compile(
            "(?<comment>//[^\\n]*|/\\*[\\s\\S]*?\\*/)"
            + "|(?<text>\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\")"
            + "|(?<char>'(?:\\\\.|[^'\\\\\\n])*')"
            + "|(?<annotation>@\\w+)"
            + "|(?<number>\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?)[lLfFdD]?\\b)"
            + "|(?<keyword>\\b(?:" + KEYWORDS + ")\\b)"
            + "|(?<type>\\b[A-Z]\\w*\\b)");

    /** Mismas categorías que Java, con palabras clave de Kotlin. "$" en cadenas es plantilla, no se separa. */
    private static final Pattern KOTLIN_TOKENS = Pattern.compile(
            "(?<comment>//[^\\n]*|/\\*[\\s\\S]*?\\*/)"
            + "|(?<text>\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\")"
            + "|(?<char>'(?:\\\\.|[^'\\\\\\n])*')"
            + "|(?<annotation>@\\w+)"
            + "|(?<number>\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?)[LlFfDd]?\\b)"
            + "|(?<keyword>\\b(?:" + KOTLIN_KEYWORDS + ")\\b)"
            + "|(?<type>\\b[A-Z]\\w*\\b)");

    private static final Color KEYWORD_COLOR = new Color(0x9FB2CA);
    private static final Color TYPE_COLOR = new Color(0xC0AC90);
    private static final Color STRING_COLOR = new Color(0x9BB2A3);
    private static final Color NUMBER_COLOR = new Color(0xC0AC90);
    private static final Color COMMENT_COLOR = new Color(0xA7AFB8);
    private static final Color ANNOTATION_COLOR = new Color(0xB5A5C1);

    private static final SimpleAttributeSet BASE = style(Theme.TEXT, false);
    private static final SimpleAttributeSet KEYWORD = style(KEYWORD_COLOR, false);
    private static final SimpleAttributeSet TYPE = style(TYPE_COLOR, false);
    private static final SimpleAttributeSet STRING = style(STRING_COLOR, false);
    private static final SimpleAttributeSet NUMBER = style(NUMBER_COLOR, false);
    private static final SimpleAttributeSet COMMENT = style(COMMENT_COLOR, true);
    private static final SimpleAttributeSet ANNOTATION = style(ANNOTATION_COLOR, false);

    private JavaHighlighter() {
    }

    /** Resaltado de Java (comportamiento original). */
    public static void apply(StyledDocument doc) {
        apply(doc, codebench.engine.Language.JAVA);
    }

    /** Aplica los estilos según el lenguaje. Debe llamarse en el hilo de eventos de Swing. */
    public static void apply(StyledDocument doc, codebench.engine.Language language) {
        try {
            int length = doc.getLength();
            String text = doc.getText(0, length);
            List<Run> runs = new ArrayList<>();
            int done = 0;
            Matcher m = tokens(language).matcher(text);
            while (m.find()) {
                if (m.start() > done) {
                    runs.add(new Run(done, m.start(), BASE));
                }
                runs.add(new Run(m.start(), m.end(), styleFor(m)));
                done = m.end();
            }
            if (done < length) {
                runs.add(new Run(done, length, BASE));
            }
            for (Run r : outdated(doc, runs)) {
                doc.setCharacterAttributes(r.start, r.end - r.start, r.style, true);
            }
        } catch (BadLocationException ignored) {
            // El documento cambió durante el resaltado: el siguiente cambio lo vuelve a resaltar.
        }
    }

    private static Pattern tokens(codebench.engine.Language language) {
        return language == codebench.engine.Language.KOTLIN ? KOTLIN_TOKENS : JAVA_TOKENS;
    }

    /**
     * Resalta solo lo que pudo cambiar tras editar el tramo {@code [from, to)} del documento, que ya estaba resaltado
     * antes de la edición. El resultado es idéntico al de {@link #apply(StyledDocument, codebench.engine.Language)}.
     * <p>
     * Los únicos tokens que cruzan líneas son los comentarios de bloque y los bloques de texto. Por eso se vuelve a
     * analizar desde el principio de la primera línea tocada (o desde el principio del token multilínea que la
     * contiene, que se lee de los estilos ya aplicados) y se para en la primera línea siguiente en la que el análisis
     * nuevo y el antiguo coinciden en no estar dentro de ningún token: desde ahí el texto no cambió y el resultado
     * tampoco. Si una línea editada contiene {@code *}{@code /} o un bloque de texto y antes existe un abridor, el
     * cierre podría emparejarse con él y se hace el análisis completo.
     */
    public static void apply(StyledDocument doc, codebench.engine.Language language, int from, int to) {
        try {
            int length = doc.getLength();
            String text = doc.getText(0, length);
            int changeStart = Math.max(0, Math.min(from, length));
            int changeEnd = Math.max(changeStart, Math.min(to, length));
            int lineStart = text.lastIndexOf('\n', changeStart - 1) + 1;
            int newline = text.indexOf('\n', changeEnd);
            int lineEnd = newline < 0 ? length : newline;
            if (changeEnd - changeStart > length / 2 || mayCloseEarlierToken(doc, text, lineStart, lineEnd)) {
                apply(doc, language);
                return;
            }
            int start = lineStart;
            while (start > 0 && insideToken(doc, start - 1)) {
                start = doc.getCharacterElement(start - 1).getStartOffset();
            }

            List<Run> runs = new ArrayList<>();
            Matcher m = tokens(language).matcher(text);
            boolean found = m.find(start);
            int done = start;
            scan:
            while (true) {
                int nextStart = found ? m.start() : length;
                // Un salto de línea que ningún token nuevo cubre y que antes tampoco estaba dentro de un token:
                // el resto del documento no cambia.
                int line = text.indexOf('\n', Math.max(done, lineEnd));
                while (line >= 0 && line < nextStart) {
                    if (!insideToken(doc, line)) {
                        runs.add(new Run(done, line + 1, BASE));
                        break scan;
                    }
                    line = text.indexOf('\n', line + 1);
                }
                if (!found) {
                    if (done < length) {
                        runs.add(new Run(done, length, BASE));
                    }
                    break;
                }
                if (m.start() > done) {
                    runs.add(new Run(done, m.start(), BASE));
                }
                runs.add(new Run(m.start(), m.end(), styleFor(m)));
                done = m.end();
                found = m.find();
            }
            for (Run r : outdatedWithin(doc, runs)) {
                doc.setCharacterAttributes(r.start, r.end - r.start, r.style, true);
            }
        } catch (BadLocationException ignored) {
            // El documento cambió durante el resaltado: el siguiente cambio lo vuelve a resaltar.
        }
    }

    /** Si el carácter ya está dentro de un comentario o de una cadena: así lo dejó el último resaltado. */
    private static boolean insideToken(StyledDocument doc, int offset) {
        Color color = StyleConstants.getForeground(doc.getCharacterElement(offset).getAttributes());
        return color.equals(COMMENT_COLOR) || color.equals(STRING_COLOR);
    }

    /**
     * Si las líneas editadas pueden cerrar algo que se abrió antes. Un {@code /*} que quedó sin estilo de comentario
     * es un abridor sin cerrar (no había ningún cierre después), y el cierre nuevo se emparejaría con él. Para los
     * bloques de texto no se distingue: cualquier {@code """} anterior cuenta.
     */
    private static boolean mayCloseEarlierToken(StyledDocument doc, String text, int lineStart, int lineEnd) {
        if (contains(text, "*/", lineStart, lineEnd)) {
            for (int opener = text.lastIndexOf("/*", lineStart - 1); opener >= 0;
                 opener = opener == 0 ? -1 : text.lastIndexOf("/*", opener - 1)) {
                if (!insideToken(doc, opener)) {
                    return true;
                }
            }
        }
        return contains(text, "\"\"\"", lineStart, lineEnd) && text.lastIndexOf("\"\"\"", lineStart - 1) >= 0;
    }

    private static boolean contains(String text, String needle, int start, int end) {
        int index = text.indexOf(needle, start);
        return index >= 0 && index + needle.length() <= end;
    }

    /** Como {@link #outdated}, pero consultando el elemento de cada tramo: para tramos cortos y separados. */
    private static List<Run> outdatedWithin(StyledDocument doc, List<Run> runs) {
        List<Run> result = new ArrayList<>();
        for (Run run : runs) {
            int position = run.start;
            while (position < run.end) {
                Element leaf = doc.getCharacterElement(position);
                int end = Math.min(run.end, leaf.getEndOffset());
                if (!sameStyle(leaf.getAttributes(), run.style)) {
                    addMerged(result, position, end, run.style);
                }
                position = end;
            }
        }
        return result;
    }

    /** Tramo de texto con un único estilo. */
    private static final class Run {
        final int start;
        final int end;
        final SimpleAttributeSet style;

        Run(int start, int end, SimpleAttributeSet style) {
            this.start = start;
            this.end = end;
            this.style = style;
        }
    }

    /**
     * Tramos cuyo estilo en el documento no es el que toca. Al escribir suele ser uno o ninguno: cambiar
     * solo esos evita que Swing recalcule y repinte el archivo entero en cada pulsación.
     */
    private static List<Run> outdated(StyledDocument doc, List<Run> runs) {
        List<Run> result = new ArrayList<>();
        Element root = doc.getDefaultRootElement();
        int index = 0;
        for (int p = 0; p < root.getElementCount(); p++) {
            Element paragraph = root.getElement(p);
            for (int c = 0; c < paragraph.getElementCount(); c++) {
                Element leaf = paragraph.getElement(c);
                while (index < runs.size() && runs.get(index).end <= leaf.getStartOffset()) {
                    index++;
                }
                for (int i = index; i < runs.size() && runs.get(i).start < leaf.getEndOffset(); i++) {
                    Run run = runs.get(i);
                    if (!sameStyle(leaf.getAttributes(), run.style)) {
                        addMerged(result, Math.max(run.start, leaf.getStartOffset()),
                                Math.min(run.end, leaf.getEndOffset()), run.style);
                    }
                }
            }
        }
        return result;
    }

    private static void addMerged(List<Run> runs, int start, int end, SimpleAttributeSet style) {
        Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
        if (last != null && last.end == start && last.style == style) {
            runs.set(runs.size() - 1, new Run(last.start, end, style));
        } else {
            runs.add(new Run(start, end, style));
        }
    }

    private static boolean sameStyle(AttributeSet actual, SimpleAttributeSet wanted) {
        return StyleConstants.getForeground(actual).equals(StyleConstants.getForeground(wanted))
                && StyleConstants.isItalic(actual) == StyleConstants.isItalic(wanted)
                && StyleConstants.getFontSize(actual) == StyleConstants.getFontSize(wanted)
                && StyleConstants.getFontFamily(actual).equals(StyleConstants.getFontFamily(wanted));
    }

    private static SimpleAttributeSet styleFor(Matcher m) {
        if (m.group("comment") != null) {
            return COMMENT;
        }
        if (m.group("text") != null || m.group("char") != null) {
            return STRING;
        }
        if (m.group("annotation") != null) {
            return ANNOTATION;
        }
        if (m.group("number") != null) {
            return NUMBER;
        }
        if (m.group("keyword") != null) {
            return KEYWORD;
        }
        if (m.group("type") != null) {
            return TYPE;
        }
        return BASE;
    }

    private static SimpleAttributeSet style(Color color, boolean italic) {
        SimpleAttributeSet set = new SimpleAttributeSet();
        StyleConstants.setForeground(set, color);
        StyleConstants.setFontFamily(set, Theme.MONO.getFamily());
        StyleConstants.setFontSize(set, Theme.MONO.getSize());
        StyleConstants.setItalic(set, italic);
        return set;
    }
}
