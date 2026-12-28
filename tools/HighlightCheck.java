import codebench.engine.Language;
import codebench.ui.CodeEditor;
import codebench.ui.DirtyRange;
import codebench.ui.JavaHighlighter;

import javax.swing.JTextPane;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * El resaltado incremental de JavaHighlighter da exactamente los mismos estilos que el resaltado completo.
 * Aplica ediciones aleatorias (insertar, borrar, pegar bloques, abrir y cerrar comentarios y bloques de texto,
 * con varias ediciones entre dos resaltados) y compara cada resultado con el de un documento nuevo del mismo texto.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" HighlightCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class HighlightCheck {

    private static final String JAVA_BASE = String.join("\n",
            "package demo;",
            "",
            "/**",
            " * Cabecera de ejemplo.",
            " */",
            "public class Main {",
            "    // comentario de línea",
            "    @Override",
            "    public static void main(String[] args) {",
            "        int total = 0x1F + 42;",
            "        String texto = \"hola\\n\" + 'c';",
            "        /* un comentario",
            "           de varias líneas */",
            "        String bloque = \"\"\"",
            "            primera",
            "            segunda \"cita\"",
            "            \"\"\";",
            "        for (int i = 0; i < total; i++) {",
            "            System.out.println(texto + i);",
            "        }",
            "    }",
            "}",
            "");

    private static final String KOTLIN_BASE = String.join("\n",
            "package demo",
            "",
            "/* cabecera",
            "   de varias líneas */",
            "fun main() {",
            "    val texto = \"hola\"",
            "    // comentario",
            "    val bloque = \"\"\"",
            "        uno",
            "        dos",
            "    \"\"\"",
            "    println(texto + 42)",
            "}",
            "");

    private static final String[] SNIPPETS = {
            "/*", "*/", "/* x */", "\"\"\"", "\"", "'", "//", "\n", "\n\n", " ", "x", "int ", "String ", "@Ann ",
            "42", "0x1F", "// c\n", "*", "/", "\\", "\"\"", "{", "}", ";", "true", "Foo", "/**\n * doc\n */\n",
            "\"\"\"\ntexto\n\"\"\"", "/* a\nb */", "a\nb\nc\n", "\t", "é", "val ", "fun ",
    };

    private final Random random;
    private int checked;

    private HighlightCheck(long seed) {
        random = new Random(seed);
    }

    public static void main(String[] args) throws Exception {
        directed();
        int total = 0;
        for (long seed = 1; seed <= 12; seed++) {
            HighlightCheck check = new HighlightCheck(seed);
            check.randomRun(JAVA_BASE, Language.JAVA, 400);
            check.randomRun(KOTLIN_BASE, Language.KOTLIN, 250);
            total += check.checked;
        }
        endToEnd();
        System.out.println("OK HighlightCheck (" + total + " comparaciones aleatorias)");
    }

    // ── Casos dirigidos ─────────────────────────────────────────────

    private static void directed() throws Exception {
        // Abrir un comentario de bloque sin cerrar, y cerrarlo más abajo.
        Session s = new Session("a\nb\nc\nd\ne\n", Language.JAVA);
        s.insert(2, "/*");
        s.highlight();
        s.compare("abrir sin cerrar");
        s.insert(s.text().indexOf("d\n"), "*/");
        s.highlight();
        s.compare("cerrar más abajo");
        s.remove(s.text().indexOf("*/"), 2);
        s.highlight();
        s.compare("quitar el cierre");

        // Texto dentro de un comentario que ocupa varias líneas.
        s = new Session(JAVA_BASE, Language.JAVA);
        s.insert(s.text().indexOf("de varias"), "mucho ");
        s.highlight();
        s.compare("editar dentro de un comentario de bloque");
        s.remove(s.text().indexOf("/* un"), 2);
        s.highlight();
        s.compare("borrar el abridor de un comentario");
        s.insert(s.text().indexOf("// comentario"), "/*");
        s.highlight();
        s.compare("abrir un comentario antes de otros");

        // Bloque de texto: abrir, cerrar, partir en dos.
        s = new Session(JAVA_BASE, Language.JAVA);
        s.insert(s.text().indexOf("primera"), "\n");
        s.highlight();
        s.compare("salto de línea dentro de un bloque de texto");
        s.remove(s.text().indexOf("\"\"\";"), 3);
        s.highlight();
        s.compare("quitar el cierre de un bloque de texto");
        s.insert(s.text().indexOf("for ("), "\"\"\"");
        s.highlight();
        s.compare("cerrar un bloque de texto más abajo");

        // Pegar muchas líneas y borrarlas.
        s = new Session(JAVA_BASE, Language.KOTLIN);
        s.insert(s.text().indexOf("fun") < 0 ? 0 : s.text().indexOf("fun"), JAVA_BASE);
        s.highlight();
        s.compare("pegar un documento entero");
        s.remove(0, s.text().length() / 2);
        s.highlight();
        s.compare("borrar la mitad");
        s.remove(0, s.text().length());
        s.highlight();
        s.compare("vaciar el documento");
        s.insert(0, "x");
        s.highlight();
        s.compare("escribir en un documento vacío");

        // Varias ediciones entre dos resaltados, como cuando se teclea más rápido que el temporizador.
        s = new Session(JAVA_BASE, Language.JAVA);
        s.insert(5, "/*");
        s.insert(s.text().length() - 3, "*/");
        s.remove(10, 4);
        s.highlight();
        s.compare("varias ediciones juntas");
    }

    // ── Ediciones aleatorias ────────────────────────────────────────

    private void randomRun(String base, Language language, int steps) throws Exception {
        Session s = new Session(base, language);
        for (int step = 0; step < steps; step++) {
            int batch = 1 + (random.nextInt(4) == 0 ? random.nextInt(3) : 0);
            StringBuilder log = new StringBuilder();
            for (int i = 0; i < batch; i++) {
                log.append(edit(s)).append("; ");
            }
            s.highlight();
            s.compare("paso " + step + " (" + language + "): " + log);
            checked++;
        }
    }

    private String edit(Session s) throws BadLocationException {
        String text = s.text();
        int length = text.length();
        int kind = random.nextInt(10);
        if (kind < 5 || length == 0) {
            String snippet = SNIPPETS[random.nextInt(SNIPPETS.length)];
            int offset = random.nextInt(length + 1);
            s.insert(offset, snippet);
            return "insertar " + show(snippet) + " en " + offset;
        }
        if (kind < 8) {
            int offset = random.nextInt(length);
            int count = 1 + random.nextInt(Math.min(6, length - offset));
            s.remove(offset, count);
            return "borrar " + count + " en " + offset;
        }
        int offset = random.nextInt(length);
        int count = 1 + random.nextInt(Math.min(40, length - offset));
        String snippet = SNIPPETS[random.nextInt(SNIPPETS.length)];
        s.remove(offset, count);
        s.insert(Math.min(offset, s.text().length()), snippet);
        return "reemplazar " + count + " en " + offset + " por " + show(snippet);
    }

    private static String show(String text) {
        return "«" + text.replace("\n", "\\n").replace("\t", "\\t") + "»";
    }

    // ── De punta a punta con el editor ──────────────────────────────

    /** El editor sigue el tramo editado él solo: se editan documento y resaltado como lo haría el teclado. */
    private static void endToEnd() throws Exception {
        CodeEditor editor = new CodeEditor("");
        editor.setSize(900, 600);
        editor.doLayout();
        Field paneField = CodeEditor.class.getDeclaredField("pane");
        paneField.setAccessible(true);
        JTextPane pane = (JTextPane) paneField.get(editor);
        Method highlight = CodeEditor.class.getDeclaredMethod("highlight");
        highlight.setAccessible(true);
        editor.setEditable(true, "");
        editor.setText(JAVA_BASE);
        Random random = new Random(99);
        Document doc = pane.getDocument();
        for (int step = 0; step < 300; step++) {
            int times = 1 + random.nextInt(3);
            for (int i = 0; i < times; i++) {
                int length = doc.getLength();
                if (random.nextInt(3) == 0 && length > 0) {
                    int offset = random.nextInt(length);
                    doc.remove(offset, 1 + random.nextInt(Math.min(5, length - offset)));
                } else {
                    doc.insertString(random.nextInt(length + 1), SNIPPETS[random.nextInt(SNIPPETS.length)], null);
                }
            }
            highlight.invoke(editor);
            DefaultStyledDocument fresh = new DefaultStyledDocument();
            fresh.insertString(0, doc.getText(0, doc.getLength()), null);
            JavaHighlighter.apply(fresh, Language.JAVA);
            String difference = difference((StyledDocument) doc, fresh);
            if (difference != null) {
                throw new AssertionError("CodeEditor, paso " + step + ": " + difference);
            }
        }
    }

    // ── Comparación ─────────────────────────────────────────────────

    /** Un documento resaltado de forma incremental y el seguimiento del tramo editado, como en CodeEditor. */
    private static final class Session {
        private final DefaultStyledDocument doc = new DefaultStyledDocument();
        private final DirtyRange dirty = new DirtyRange();
        private final Language language;

        Session(String text, Language language) throws BadLocationException {
            this.language = language;
            doc.insertString(0, text, null);
            JavaHighlighter.apply(doc, language);
            doc.addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    dirty.inserted(e.getOffset(), e.getLength());
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    dirty.removed(e.getOffset(), e.getLength());
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                }
            });
        }

        String text() throws BadLocationException {
            return doc.getText(0, doc.getLength());
        }

        void insert(int offset, String text) throws BadLocationException {
            doc.insertString(offset, text, null);
        }

        void remove(int offset, int length) throws BadLocationException {
            doc.remove(offset, length);
        }

        void highlight() {
            if (!dirty.isEmpty()) {
                JavaHighlighter.apply(doc, language, dirty.from(), dirty.to());
                dirty.clear();
            }
        }

        void compare(String what) throws BadLocationException {
            DefaultStyledDocument fresh = new DefaultStyledDocument();
            fresh.insertString(0, text(), null);
            JavaHighlighter.apply(fresh, language);
            String difference = difference(doc, fresh);
            if (difference != null) {
                throw new AssertionError(what + ": " + difference);
            }
        }
    }

    /** Primer punto donde los estilos de los dos documentos difieren, o null si son idénticos. */
    private static String difference(StyledDocument actual, StyledDocument expected) throws BadLocationException {
        String a = actual.getText(0, actual.getLength());
        String b = expected.getText(0, expected.getLength());
        if (!a.equals(b)) {
            return "los textos difieren";
        }
        List<String> actualRuns = runs(actual);
        List<String> expectedRuns = runs(expected);
        if (actualRuns.equals(expectedRuns)) {
            return null;
        }
        for (int i = 0; i < Math.min(actualRuns.size(), expectedRuns.size()); i++) {
            if (!actualRuns.get(i).equals(expectedRuns.get(i))) {
                String[] parts = expectedRuns.get(i).split(":", 2);
                int offset = Integer.parseInt(parts[0]);
                int end = Math.min(a.length(), offset + 40);
                return "estilos distintos desde " + offset + " (esperado " + expectedRuns.get(i) + ", hay "
                        + actualRuns.get(i) + ") cerca de «" + a.substring(offset, end).replace("\n", "\\n") + "»";
            }
        }
        return "distinto número de tramos (" + actualRuns.size() + " y " + expectedRuns.size() + ")";
    }

    /** Tramos de estilo uniforme: "inicio:color:cursiva:tamaño:familia". */
    private static List<String> runs(StyledDocument doc) {
        List<String> runs = new ArrayList<>();
        String last = null;
        int length = doc.getLength();
        int position = 0;
        while (position < length) {
            Element leaf = doc.getCharacterElement(position);
            AttributeSet attributes = leaf.getAttributes();
            String signature = StyleConstants.getForeground(attributes).getRGB() + ":"
                    + StyleConstants.isItalic(attributes) + ":" + StyleConstants.getFontSize(attributes) + ":"
                    + StyleConstants.getFontFamily(attributes);
            if (!signature.equals(last)) {
                runs.add(position + ":" + signature);
                last = signature;
            }
            position = Math.min(length, leaf.getEndOffset());
        }
        return runs;
    }
}
