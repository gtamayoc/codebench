import codebench.ui.CodeEditor;

import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.StyledDocument;
import java.awt.Graphics;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * Regresión del deshacer de CodeEditor (Ctrl+Z / Ctrl+Y) con resaltado de sintaxis activo.
 * Antes, UndoManager dejaba el árbol de párrafos corrupto tras resaltar: texto duplicado en pantalla.
 * Ver CodeEditor.recordChange() y CodeEditor.undo().
 *
 * Desde la raíz del proyecto (no necesita pantalla):
 *   javac -encoding UTF-8 -d out -cp "lib/*" -sourcepath src tools/EditorUndoCheck.java
 *   java -Djava.awt.headless=true -cp "out;lib/*" EditorUndoCheck
 * Sale con código 0 si todo pasa; 1 si algo falla.
 */
public final class EditorUndoCheck {

    private static final String CHARS = "abcdefgxyz (){};=\"'.,0123456789";
    private static final String[] BLOCKS = {
            "    public static boolean isIsomorphic(String s, String t) {\n        int lengS = s.length();\n",
            "\n",
            "x",
            "        char[] comS = s.toCharArray();\n        char[] comT = t.toCharArray();\n",
    };

    private final CodeEditor editor;
    private final JTextPane pane;
    private final Method highlight;
    private final Set<String> seen = new HashSet<>();
    private boolean inHistoryOp;

    private EditorUndoCheck(String initial) throws Exception {
        editor = new CodeEditor("");
        editor.setSize(900, 600);
        editor.doLayout();
        Field paneField = CodeEditor.class.getDeclaredField("pane");
        paneField.setAccessible(true);
        pane = (JTextPane) paneField.get(editor);
        highlight = CodeEditor.class.getDeclaredMethod("highlight");
        highlight.setAccessible(true);
        editor.setEditable(true, "");
        editor.setText(initial);
        pane.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                remember();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                remember();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        remember();
    }

    /** Textos que el usuario ha visto: un deshacer solo puede volver a uno de ellos. */
    private void remember() {
        if (!inHistoryOp) {
            seen.add(text());
        }
    }

    private String text() {
        try {
            StyledDocument doc = (StyledDocument) pane.getDocument();
            return doc.getText(0, doc.getLength());
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void type(String s) {
        pane.replaceSelection(s);
    }

    private void key(String action) {
        pane.getActionMap().get(action).actionPerformed(new ActionEvent(pane, ActionEvent.ACTION_PERFORMED, action));
    }

    private void undo() {
        historyOp("cb-undo");
    }

    private void redo() {
        historyOp("cb-redo");
    }

    private void historyOp(String action) {
        inHistoryOp = true;
        try {
            key(action);
        } finally {
            inHistoryOp = false;
        }
        if (!seen.contains(text())) {
            fail(action + ": el texto no coincide con ningún estado anterior: " + show(text()));
        }
    }

    private void highlightNow() {
        try {
            highlight.invoke(editor);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : new IllegalStateException(cause);
        }
    }

    private void caretToEnd() {
        pane.setCaretPosition(pane.getDocument().getLength());
    }

    /** Párrafos contiguos, texto de cada párrafo igual a su línea, hojas contiguas, y pintado sin excepciones. */
    private void checkModel(String step) throws BadLocationException {
        StyledDocument doc = (StyledDocument) pane.getDocument();
        String[] lines = text().split("\n", -1);
        Element root = doc.getDefaultRootElement();
        if (root.getElementCount() != lines.length) {
            fail(step + ": párrafos del modelo=" + root.getElementCount() + " pero líneas=" + lines.length);
        }
        int expectedStart = 0;
        for (int i = 0; i < root.getElementCount(); i++) {
            Element p = root.getElement(i);
            if (p.getStartOffset() != expectedStart) {
                fail(step + ": párrafo " + (i + 1) + " empieza en " + p.getStartOffset() + ", debería en " + expectedStart);
            }
            expectedStart = p.getEndOffset();
            int end = Math.min(p.getEndOffset(), doc.getLength());
            String paragraph = doc.getText(p.getStartOffset(), end - p.getStartOffset());
            String expected = lines[i] + (i < lines.length - 1 ? "\n" : "");
            if (!paragraph.equals(expected)) {
                fail(step + ": párrafo " + (i + 1) + " contiene " + show(paragraph) + " y debería " + show(expected));
            }
            int leafPos = p.getStartOffset();
            for (int c = 0; c < p.getElementCount(); c++) {
                Element leaf = p.getElement(c);
                if (leaf.getStartOffset() != leafPos) {
                    fail(step + ": hoja " + c + " del párrafo " + (i + 1) + " mal colocada");
                }
                leafPos = leaf.getEndOffset();
            }
            if (leafPos != p.getEndOffset()) {
                fail(step + ": hojas del párrafo " + (i + 1) + " no cubren el párrafo");
            }
        }
        if (expectedStart != doc.getLength() + 1) {
            fail(step + ": el último párrafo no llega al final del documento");
        }
        BufferedImage img = new BufferedImage(900, 600, BufferedImage.TYPE_INT_RGB);
        Graphics g = img.createGraphics();
        try {
            editor.paint(g);
        } finally {
            g.dispose();
        }
    }

    private static void fail(String message) {
        throw new IllegalStateException(message);
    }

    private static void expectText(EditorUndoCheck e, String expected, String step) {
        String actual = e.text();
        if (!Objects.equals(actual, expected)) {
            fail(step + ": esperado " + show(expected) + ", obtenido " + show(actual));
        }
    }

    private static String show(String s) {
        return "\"" + s.replace("\n", "\\n") + "\"";
    }

    // ── Casos ───────────────────────────────────────────────────────

    /** El caso que dejó el editor corrupto: Enter, comilla, resaltar, Ctrl+Z. */
    private static void casoMinimo() throws Exception {
        EditorUndoCheck e = new EditorUndoCheck("public class Main {");
        e.key("cb-enter");
        e.type("\"");
        e.highlightNow();
        e.undo();
        expectText(e, "\npublic class Main {", "tras Ctrl+Z");
        e.checkModel("tras Ctrl+Z");
    }

    /** Lo escrito seguido se deshace de una vez; rehacer lo devuelve; deshacer de más no falla. */
    private static void escrituraAgrupada() throws Exception {
        EditorUndoCheck e = new EditorUndoCheck("abc");
        e.caretToEnd();
        e.type("x");
        e.type("y");
        e.type("z");
        e.undo();
        expectText(e, "abc", "un Ctrl+Z tras escribir xyz");
        e.redo();
        expectText(e, "abcxyz", "Ctrl+Y");
        e.undo();
        expectText(e, "abc", "Ctrl+Z tras rehacer");
        e.undo();
        expectText(e, "abc", "Ctrl+Z sin historial no cambia el texto");
        e.checkModel("deshacer sin historial");
    }

    /** Enter separa los pasos de deshacer. */
    private static void enterSeparaPasos() throws Exception {
        EditorUndoCheck e = new EditorUndoCheck("abc");
        e.caretToEnd();
        e.type("x");
        e.key("cb-enter");
        e.type("y");
        expectText(e, "abcx\ny", "antes de deshacer");
        e.undo();
        expectText(e, "abcx\n", "primer Ctrl+Z");
        e.undo();
        expectText(e, "abcx", "segundo Ctrl+Z");
        e.undo();
        expectText(e, "abc", "tercer Ctrl+Z");
    }

    /** Resaltar entre ediciones no cambia lo que se deshace. */
    private static void resaltadoNoAfectaDeshacer() throws Exception {
        EditorUndoCheck e = new EditorUndoCheck("abc");
        e.caretToEnd();
        e.type("x");
        e.highlightNow();
        e.key("cb-enter");
        e.highlightNow();
        e.undo();
        expectText(e, "abcx", "deshacer el Enter tras resaltar");
        e.checkModel("tras deshacer el Enter");
        e.undo();
        expectText(e, "abc", "deshacer la x");
        e.checkModel("tras deshacer la x");
    }

    /** Operaciones aleatorias con semilla fija; cada paso comprueba el modelo. */
    private static void fuzz(long seed, int steps) throws Exception {
        Random rnd = new Random(seed);
        EditorUndoCheck e = new EditorUndoCheck(String.join("\n",
                "public class Main {",
                "    public static void main(String[] args) {",
                "        System.out.println(\"hola\");",
                "    }",
                "}"));
        List<String> done = new ArrayList<>();
        for (int i = 0; i < steps; i++) {
            int op = rnd.nextInt(100);
            String what;
            if (op < 30) {
                char c = CHARS.charAt(rnd.nextInt(CHARS.length()));
                e.type(String.valueOf(c));
                what = "escribir '" + c + "'";
            } else if (op < 40) {
                e.key("cb-enter");
                what = "Enter";
            } else if (op < 45) {
                e.key("cb-tab");
                what = "Tab";
            } else if (op < 55) {
                int which = rnd.nextInt(BLOCKS.length);
                e.type(BLOCKS[which]);
                what = "pegar bloque " + which;
            } else if (op < 62) {
                int caret = e.pane.getCaretPosition();
                if (caret > 0) {
                    e.pane.getDocument().remove(caret - 1, 1);
                }
                what = "retroceso";
            } else if (op < 74) {
                e.undo();
                what = "Ctrl+Z";
            } else if (op < 80) {
                e.redo();
                what = "Ctrl+Y";
            } else if (op < 88) {
                int p = rnd.nextInt(2000);
                e.pane.setCaretPosition(Math.min(p, e.pane.getDocument().getLength()));
                what = "cursor a " + p;
            } else {
                e.highlightNow();
                what = "resaltar";
            }
            if (rnd.nextInt(100) < 35) {
                e.highlightNow();
            }
            done.add(what);
            try {
                e.checkModel((i + 1) + ". " + what);
            } catch (IllegalStateException ex) {
                throw new IllegalStateException(ex.getMessage() + " (semilla " + seed + ", últimos pasos: "
                        + done.subList(Math.max(0, done.size() - 6), done.size()) + ")", ex);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        List<String> pasos = new ArrayList<>();
        Throwable[] error = {null};
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    run("caso mínimo (Enter, comilla, resaltar, Ctrl+Z)", EditorUndoCheck::casoMinimo, pasos);
                    run("escritura agrupada y deshacer sin historial", EditorUndoCheck::escrituraAgrupada, pasos);
                    run("Enter separa pasos", EditorUndoCheck::enterSeparaPasos, pasos);
                    run("resaltado no afecta a deshacer", EditorUndoCheck::resaltadoNoAfectaDeshacer, pasos);
                    for (long seed = 1; seed <= 20; seed++) {
                        final long s = seed;
                        run("fuzz semilla " + s, () -> fuzz(s, 300), pasos);
                    }
                } catch (Throwable t) {
                    error[0] = t;
                }
            });
        } catch (InvocationTargetException e) {
            error[0] = e.getCause();
        }
        pasos.forEach(System.out::println);
        if (error[0] != null) {
            System.out.println("FALLO: " + error[0]);
            System.exit(1);
        }
        System.out.println("Todo correcto: " + pasos.size() + " comprobaciones.");
        System.exit(0);
    }

    private interface Scenario {
        void run() throws Exception;
    }

    /** Ejecuta un caso; el primer fallo corta la batería. */
    private static void run(String name, Scenario scenario, List<String> log) {
        try {
            scenario.run();
            log.add("OK    " + name);
        } catch (Exception e) {
            throw new IllegalStateException(name + ": " + e.getMessage(), e);
        }
    }
}
