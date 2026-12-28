package codebench.ui;

import javax.swing.JEditorPane;
import javax.swing.SwingUtilities;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Estilizado y vista previa de las notas sin trabajo de más:
 * <ul>
 *   <li>MarkdownStyler.applyEdited da exactamente los mismos estilos que apply, tras ediciones aleatorias que abren,
 *       cierran y parten bloques de código, con varias ediciones entre dos pintados.</li>
 *   <li>NotesPanel solo genera la vista previa si el texto cambió desde la última vez, y nunca en Edición.</li>
 * </ul>
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.NotesStyleCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class NotesStyleCheck {

    private static final String BASE = String.join("\n",
            "# Título de la nota",
            "",
            "Un párrafo con **negrita**, *cursiva*, `código` y un [enlace](https://example.com).",
            "",
            "- elemento uno",
            "- [ ] tarea pendiente con ~~tachado~~",
            "1. numerado",
            "",
            "> una cita",
            "",
            "```java",
            "int x = 1; // **no es negrita**",
            "```",
            "",
            "---",
            "",
            "## Otro apartado",
            "Texto final.",
            "",
            "```",
            "otro bloque",
            "```",
            "");

    private static final String[] SNIPPETS = {
            "```", "```java\n", "\n", "\n\n", "# ", "## T", "**b**", "*i*", "~~s~~", "`c`", "[a](http://x)", "> q",
            "- ", "1. ", "- [ ] t", "---", "texto", " ", "*", "`", "**", "~~", "[", "](", ")", "\n```\ncódigo\n```\n",
            "```\nuno\ndos\n```", "x", "é", "\t",
    };

    public static void main(String[] args) throws Exception {
        int total = 0;
        for (long seed = 1; seed <= 12; seed++) {
            total += randomRun(seed, 500);
        }
        directed();
        previewOnlyWhenNeeded();
        System.out.println("OK NotesStyleCheck (" + total + " comparaciones aleatorias)");
    }

    // ── Estilizado incremental ──────────────────────────────────────

    private static void directed() throws Exception {
        Session s = new Session(BASE);
        s.insert(s.text().indexOf("Texto final"), "```\n");
        s.paint();
        s.compare("abrir un bloque sin cerrar");
        s.insert(s.text().indexOf("Otro apartado"), "```\n");
        s.paint();
        s.compare("cerrar el bloque más arriba");
        s.remove(s.text().indexOf("```java"), 7);
        s.paint();
        s.compare("quitar la apertura de un bloque");
        s.insert(s.text().indexOf("int x"), "más **texto** ");
        s.paint();
        s.compare("editar dentro de un bloque");
        s.remove(0, s.text().length() / 2);
        s.paint();
        s.compare("borrar la mitad");
        s.remove(0, s.text().length());
        s.paint();
        s.compare("vaciar");
        s.insert(0, "x");
        s.paint();
        s.compare("escribir en vacío");
    }

    private static int randomRun(long seed, int steps) throws Exception {
        Random random = new Random(seed);
        Session s = new Session(BASE);
        for (int step = 0; step < steps; step++) {
            int batch = 1 + (random.nextInt(4) == 0 ? random.nextInt(3) : 0);
            StringBuilder log = new StringBuilder();
            for (int i = 0; i < batch; i++) {
                String text = s.text();
                int length = text.length();
                int kind = random.nextInt(10);
                if (kind < 5 || length == 0) {
                    String snippet = SNIPPETS[random.nextInt(SNIPPETS.length)];
                    int offset = random.nextInt(length + 1);
                    s.insert(offset, snippet);
                    log.append("insertar «").append(snippet.replace("\n", "\\n")).append("» en ").append(offset);
                } else if (kind < 8) {
                    int offset = random.nextInt(length);
                    int count = 1 + random.nextInt(Math.min(8, length - offset));
                    s.remove(offset, count);
                    log.append("borrar ").append(count).append(" en ").append(offset);
                } else {
                    int offset = random.nextInt(length);
                    int count = 1 + random.nextInt(Math.min(40, length - offset));
                    String snippet = SNIPPETS[random.nextInt(SNIPPETS.length)];
                    s.remove(offset, count);
                    s.insert(Math.min(offset, s.text().length()), snippet);
                    log.append("reemplazar ").append(count).append(" en ").append(offset);
                }
                log.append("; ");
            }
            s.paint();
            s.compare("semilla " + seed + ", paso " + step + ": " + log);
        }
        return steps;
    }

    /** Un documento pintado de forma incremental y el seguimiento del tramo editado, como en NotesPanel. */
    private static final class Session {
        private final DefaultStyledDocument doc = new DefaultStyledDocument();
        private final DirtyRange dirty = new DirtyRange();

        Session(String text) throws BadLocationException {
            doc.insertString(0, text, null);
            MarkdownStyler.apply(doc, NotesPalette.DARK);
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

        void paint() {
            if (!dirty.isEmpty()) {
                MarkdownStyler.applyEdited(doc, NotesPalette.DARK, dirty.from(), dirty.to());
                dirty.clear();
            }
        }

        void compare(String what) throws BadLocationException {
            DefaultStyledDocument fresh = new DefaultStyledDocument();
            fresh.insertString(0, text(), null);
            MarkdownStyler.apply(fresh, NotesPalette.DARK);
            List<String> actual = runs(doc);
            List<String> expected = runs(fresh);
            if (!actual.equals(expected)) {
                for (int i = 0; i < Math.min(actual.size(), expected.size()); i++) {
                    if (!actual.get(i).equals(expected.get(i))) {
                        throw new AssertionError(what + ": estilos distintos (esperado " + expected.get(i)
                                + ", hay " + actual.get(i) + ")");
                    }
                }
                throw new AssertionError(what + ": distinto número de tramos (" + actual.size() + " y "
                        + expected.size() + ")");
            }
        }
    }

    /** Tramos de estilo uniforme: "inicio:atributos". */
    private static List<String> runs(StyledDocument doc) {
        List<String> runs = new ArrayList<>();
        String last = null;
        int length = doc.getLength();
        int position = 0;
        while (position < length) {
            Element leaf = doc.getCharacterElement(position);
            AttributeSet a = leaf.getAttributes();
            String signature = StyleConstants.getForeground(a).getRGB()
                    + ":" + (a.isDefined(StyleConstants.Background) ? StyleConstants.getBackground(a).getRGB() : "-")
                    + ":" + StyleConstants.isBold(a) + ":" + StyleConstants.isItalic(a)
                    + ":" + StyleConstants.isStrikeThrough(a) + ":" + StyleConstants.getFontFamily(a);
            if (!signature.equals(last)) {
                runs.add(position + ":" + signature);
                last = signature;
            }
            position = Math.min(length, leaf.getEndOffset());
        }
        return runs;
    }

    // ── Vista previa ────────────────────────────────────────────────

    private static void previewOnlyWhenNeeded() throws Exception {
        Path project = Files.createTempDirectory("notes-style-");
        try {
            Files.write(project.resolve("notes.md"), "# Título\n\nTexto **negrita**.\n".getBytes(StandardCharsets.UTF_8));
            SwingUtilities.invokeAndWait(() -> {
                try {
                    previewCase(project);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            Files.deleteIfExists(project.resolve("notes.md"));
            Files.deleteIfExists(project);
        }
    }

    private static void previewCase(Path project) throws Exception {
        Theme.install();
        NotesPanel panel = new NotesPanel(project, null, null);
        panel.setSize(720, 380);
        panel.load();
        JEditorPane preview = (JEditorPane) field("preview", panel);
        javax.swing.AbstractButton edit = (javax.swing.AbstractButton) field("editChip", panel);
        javax.swing.AbstractButton split = (javax.swing.AbstractButton) field("splitChip", panel);
        javax.swing.AbstractButton view = (javax.swing.AbstractButton) field("previewChip", panel);
        Document notes = ((javax.swing.JTextPane) field("notesArea", panel)).getDocument();
        int[] renders = {0};
        expect(panel.previewRenders() == 0, "al cargar en Edición no se genera la vista previa (" + panel.previewRenders() + ")");
        notes.insertString(0, "a", null);
        notes.insertString(0, "b", null);
        expect(panel.previewRenders() == 0, "editar en Edición no genera la vista previa (" + panel.previewRenders() + ")");

        view.doClick();
        expect(panel.previewRenders() == 1, "entrar en Vista previa con el texto cambiado la genera (" + panel.previewRenders() + ")");
        edit.doClick();
        view.doClick();
        expect(panel.previewRenders() == 1, "volver a Vista previa sin cambios no la genera otra vez (" + panel.previewRenders() + ")");
        edit.doClick();
        notes.insertString(0, "c", null);
        split.doClick();
        expect(panel.previewRenders() == 2, "tras editar, Dividida la genera una vez (" + panel.previewRenders() + ")");
        edit.doClick();
        expect(panel.previewRenders() == 2, "volver a Edición no genera nada (" + panel.previewRenders() + ")");
        split.doClick();
        expect(panel.previewRenders() == 2, "volver a Dividida sin cambios no la genera otra vez (" + panel.previewRenders() + ")");
        panel.setSize(900, 380);
        // Sin ventana, Swing publica el aviso de tamaño en la cola de eventos: se entrega aquí a mano.
        for (java.awt.event.ComponentListener listener : panel.getComponentListeners()) {
            listener.componentResized(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        }
        edit.doClick();
        split.doClick();
        expect(panel.previewRenders() == 3, "con otro ancho de panel, Dividida se genera de nuevo (" + panel.previewRenders() + ")");
    }

    private static Object field(String name, Object target) throws Exception {
        Field field = NotesPanel.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
