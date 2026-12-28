package codebench.ui;

import codebench.engine.Language;

import javax.swing.JSplitPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.Document;
import javax.swing.text.StyledDocument;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;

/**
 * Mide el trabajo de la interfaz sin abrir ventanas: arranque de Theme, construcción de paneles, resaltado,
 * vista previa de Notas, movimiento de divisores y alternancia de paneles. Informa tiempos en ms (mediana de
 * 5 repeticiones tras 2 de calentamiento) y no falla por superarlos: sirve para comparar antes y después.
 *
 * Desde la raíz del proyecto, con las clases en build/verify (ver el README):
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.UiPerfCheck
 * Sale con código 0 si todas las mediciones se completan; con 1 si alguna lanza una excepción.
 */
public final class UiPerfCheck {

    private static final int WARMUPS = 2;
    private static final int REPS = 5;
    private static final int JAVA_LINES = 5000;
    private static final int NOTE_LINES = 2000;
    private static final int DIVIDER_MOVES = 50;
    private static final int TOGGLES = 20;
    private static final int WIDTH = 1100;
    private static final int HEIGHT = 600;

    private static final List<String[]> TABLE = new ArrayList<>();

    private UiPerfCheck() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--theme")) {
            long start = System.nanoTime();
            Class.forName("codebench.ui.Theme");
            System.out.println("THEME_MS=" + String.format(Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1e6));
            return;
        }
        System.setProperty("java.awt.headless", "true");
        Path project = Files.createTempDirectory("ui-perf");
        try {
            run(project);
        } finally {
            deleteTree(project);
        }
        print();
    }

    private static void run(Path project) throws Exception {
        add("a", "Inicialización de Theme (JVM nueva, mediana de " + REPS + ")", themeInit());

        Files.write(project.resolve("notes.md"), markdown(NOTE_LINES).getBytes(StandardCharsets.UTF_8));
        String java = javaSource(JAVA_LINES);

        add("b", "Construir CodeEditor", measure(() -> {
            long t = System.nanoTime();
            new CodeEditor("");
            return System.nanoTime() - t;
        }));
        add("b", "Construir NotesPanel (sin cargar notas)", measure(() -> {
            long t = System.nanoTime();
            NotesPanel panel = new NotesPanel(project, null, null);
            long elapsed = System.nanoTime() - t;
            panel.stopAutosave();
            return elapsed;
        }));
        add("b", "Construir FileExplorer", measure(() -> {
            long t = System.nanoTime();
            new FileExplorer();
            return System.nanoTime() - t;
        }));
        add("b", "Construir ConsoleView", measure(() -> {
            long t = System.nanoTime();
            new ConsoleView("");
            return System.nanoTime() - t;
        }));

        // (c) Resaltado de código.
        add("c", "Resaltar " + JAVA_LINES + " líneas Java sin estilos (apertura)", measure(() -> {
            DefaultStyledDocument doc = new DefaultStyledDocument();
            doc.insertString(0, java, null);
            long t = System.nanoTime();
            JavaHighlighter.apply(doc, Language.JAVA);
            return System.nanoTime() - t;
        }));
        CodeEditor editor = onEdt(() -> {
            CodeEditor e = new CodeEditor("");
            e.setSize(WIDTH, HEIGHT);
            e.doLayout();
            e.setEditable(true, "");
            e.setText(java);
            return e;
        });
        Method highlight = CodeEditor.class.getDeclaredMethod("highlight");
        highlight.setAccessible(true);
        JTextPane pane = (JTextPane) field(CodeEditor.class, "pane").get(editor);
        add("c", "Resaltar tras editar una línea de código (" + JAVA_LINES + " líneas)", measure(() -> {
            Document doc = pane.getDocument();
            int offset = doc.getDefaultRootElement().getElement(JAVA_LINES / 2 + 3).getStartOffset();
            doc.insertString(offset, "x", null);
            long t = System.nanoTime();
            highlight.invoke(editor);
            long elapsed = System.nanoTime() - t;
            doc.remove(offset, 1);
            highlight.invoke(editor);
            return elapsed;
        }));

        add("c", "Resaltar tras editar un Javadoc de una línea (" + JAVA_LINES + " líneas)", measure(() -> {
            Document doc = pane.getDocument();
            int offset = doc.getDefaultRootElement().getElement(JAVA_LINES / 2).getStartOffset() + 10;
            doc.insertString(offset, "x", null);
            long t = System.nanoTime();
            highlight.invoke(editor);
            long elapsed = System.nanoTime() - t;
            doc.remove(offset, 1);
            highlight.invoke(editor);
            return elapsed;
        }));

        // (d) Notas.
        NotesPanel notes = onEdt(() -> {
            NotesPanel p = new NotesPanel(project, null, null);
            p.setSize(WIDTH, HEIGHT / 2);
            p.doLayout();
            p.load();
            return p;
        });
        Method styleAll = NotesPanel.class.getDeclaredMethod("highlightActive");
        Method preview = NotesPanel.class.getDeclaredMethod("renderPreview");
        styleAll.setAccessible(true);
        preview.setAccessible(true);
        Object notesArea = field(NotesPanel.class, "notesArea").get(notes);
        add("d", "Estilizar nota de " + NOTE_LINES + " líneas (completa)", measure(() -> {
            javax.swing.text.StyledDocument doc = (javax.swing.text.StyledDocument) ((JTextPane) notesArea).getDocument();
            long t = System.nanoTime();
            MarkdownStyler.apply(doc, NotesPalette.DARK);
            return System.nanoTime() - t;
        }));
        add("d", "Estilizar tras editar una línea (" + NOTE_LINES + " líneas)", measure(() -> {
            Document doc = ((JTextPane) notesArea).getDocument();
            int offset = doc.getDefaultRootElement().getElement(NOTE_LINES / 2).getStartOffset();
            doc.insertString(offset, "x", null);
            long t = System.nanoTime();
            styleAll.invoke(notes);
            long elapsed = System.nanoTime() - t;
            doc.remove(offset, 1);
            styleAll.invoke(notes);
            return elapsed;
        }));
        add("d", "Generar la vista previa (" + NOTE_LINES + " líneas)", measure(() -> {
            long t = System.nanoTime();
            preview.invoke(notes);
            return System.nanoTime() - t;
        }));
        onEdt(() -> {
            notes.stopAutosave();
            return null;
        });

        // (e) y (f) Divisores y paneles.
        add("e", DIVIDER_MOVES + " movimientos de divisor (editor + notas): total", measure(() -> {
            JSplitPane split = verticalSplit(project, java);
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            long t = System.nanoTime();
            for (int i = 0; i < DIVIDER_MOVES; i++) {
                split.setDividerLocation(150 + (i % 2 == 0 ? i * 4 : 400 - i * 4));
                layoutTree(split);
                paint(split, image);
            }
            return System.nanoTime() - t;
        }));
        add("e", DIVIDER_MOVES + " movimientos de divisor horizontal (panel | editor): total", measure(() -> {
            JSplitPane split = onEdt(() -> {
                CodeEditor wide = new CodeEditor("");
                wide.setEditable(true, "");
                wide.setText(java);
                JSplitPane s = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new javax.swing.JPanel(), wide);
                s.setContinuousLayout(true);
                s.setDividerSize(4);
                s.setSize(WIDTH, HEIGHT);
                s.setDividerLocation(240);
                layoutTree(s);
                return s;
            });
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            long t = System.nanoTime();
            for (int i = 0; i < DIVIDER_MOVES; i++) {
                split.setDividerLocation(200 + (i % 2 == 0 ? i * 4 : 200 - i * 4));
                layoutTree(split);
                paint(split, image);
            }
            return System.nanoTime() - t;
        }));
        add("e", "1 reajuste del editor al soltar un divisor con contorno (panel | editor)", measure(() -> {
            JSplitPane split = onEdt(() -> {
                CodeEditor wide = new CodeEditor("");
                wide.setEditable(true, "");
                wide.setText(java);
                JSplitPane s = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new javax.swing.JPanel(), wide);
                s.setContinuousLayout(false);
                s.setDividerSize(4);
                s.setSize(WIDTH, HEIGHT);
                s.setDividerLocation(240);
                layoutTree(s);
                return s;
            });
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            long t = System.nanoTime();
            split.setDividerLocation(420);
            layoutTree(split);
            paint(split, image);
            return System.nanoTime() - t;
        }));
        add("f", TOGGLES + " alternancias de un panel en un JSplitPane: total", measure(() -> {
            JSplitPane split = horizontalSplit(project);
            Component first = split.getLeftComponent();
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            long t = System.nanoTime();
            for (int i = 0; i < TOGGLES; i++) {
                boolean show = i % 2 == 1;
                first.setVisible(show);
                split.setDividerSize(show ? 4 : 0);
                split.setDividerLocation(show ? (int) (WIDTH * 0.4) : 0);
                layoutTree(split);
                paint(split, image);
            }
            return System.nanoTime() - t;
        }));
    }

    // ── Construcción de los paneles de medida ───────────────────────

    private static JSplitPane verticalSplit(Path project, String java) throws Exception {
        return onEdt(() -> {
            CodeEditor editor = new CodeEditor("");
            editor.setEditable(true, "");
            editor.setText(java);
            NotesPanel notes = new NotesPanel(project, null, null);
            notes.load();
            notes.stopAutosave();
            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editor, notes);
            split.setContinuousLayout(true);
            split.setDividerSize(6);
            split.setSize(WIDTH, HEIGHT);
            layoutTree(split);
            return split;
        });
    }

    private static JSplitPane horizontalSplit(Path project) throws Exception {
        return onEdt(() -> {
            NotesPanel notes = new NotesPanel(project, null, null);
            notes.load();
            notes.stopAutosave();
            ConsoleView console = new ConsoleView("");
            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, notes, console);
            split.setContinuousLayout(true);
            split.setDividerSize(4);
            split.setSize(WIDTH, HEIGHT / 2);
            layoutTree(split);
            return split;
        });
    }

    // ── Medición ────────────────────────────────────────────────────

    private interface Step {
        /** Hace el trabajo y devuelve los nanosegundos de la parte medida. */
        long run() throws Exception;
    }

    /** Mediana en ms de {@link #REPS} repeticiones tras {@link #WARMUPS}, cada una en el hilo de eventos. */
    private static double measure(Step step) throws Exception {
        double[] samples = new double[REPS];
        for (int i = 0; i < WARMUPS + REPS; i++) {
            long nanos = onEdt(step::run);
            if (i >= WARMUPS) {
                samples[i - WARMUPS] = nanos / 1e6;
            }
        }
        return median(samples);
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static <T> T onEdt(Callable<T> work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return work.call();
        }
        Object[] result = new Object[1];
        Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                result[0] = work.call();
            } catch (Throwable e) {
                failure[0] = e;
            }
        });
        if (failure[0] != null) {
            if (failure[0] instanceof Exception) {
                throw (Exception) failure[0];
            }
            throw new IllegalStateException(failure[0]);
        }
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }

    /** Arranque de Theme en una JVM nueva: la inicialización estática solo ocurre una vez por proceso. */
    private static double themeInit() throws IOException, InterruptedException {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        double[] samples = new double[REPS];
        for (int i = 0; i < REPS; i++) {
            Process process = new ProcessBuilder(java, "-Djava.awt.headless=true", "-cp",
                    System.getProperty("java.class.path"), "codebench.ui.UiPerfCheck", "--theme")
                    .redirectErrorStream(true).start();
            double value = Double.NaN;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("THEME_MS=")) {
                        value = Double.parseDouble(line.substring("THEME_MS=".length()));
                    }
                }
            }
            if (process.waitFor() != 0 || Double.isNaN(value)) {
                throw new IllegalStateException("La JVM de medida de Theme falló");
            }
            samples[i] = value;
        }
        return median(samples);
    }

    // ── Layout y pintado sin ventana ────────────────────────────────

    /** Un contenedor sin ventana no se valida solo: se colocan sus hijos de forma recursiva. */
    static void layoutTree(Component component) {
        if (component instanceof Container) {
            Container container = (Container) component;
            container.doLayout();
            for (Component child : container.getComponents()) {
                if (child.isVisible()) {
                    layoutTree(child);
                }
            }
        }
    }

    private static void paint(Component component, BufferedImage image) {
        Graphics2D g = image.createGraphics();
        try {
            component.paint(g);
        } finally {
            g.dispose();
        }
    }

    // ── Textos de muestra ───────────────────────────────────────────

    private static String javaSource(int lines) {
        StringBuilder text = new StringBuilder();
        int blocks = lines / 10;
        for (int i = 0; i < blocks; i++) {
            text.append("    /** Calcula el valor ").append(i).append(" del bloque. */\n");
            text.append("    public static int method").append(i).append("(int a, String b) {\n");
            text.append("        // comentario de línea ").append(i).append('\n');
            text.append("        int total = a * 42 + b.length();\n");
            text.append("        String s = \"texto \\\"con comillas\\\" \" + total;\n");
            text.append("        for (int k = 0; k < 10; k++) { total += k; }\n");
            text.append("        char c = 'x';\n");
            text.append("        @SuppressWarnings(\"unused\") List<String> l = new ArrayList<>();\n");
            text.append("        return total;\n");
            text.append("    }\n");
        }
        return text.toString();
    }

    private static String markdown(int lines) {
        StringBuilder text = new StringBuilder();
        int blocks = lines / 10;
        for (int i = 0; i < blocks; i++) {
            text.append("## Apartado ").append(i).append('\n');
            text.append("Texto con **negrita**, *cursiva*, `código` y un [enlace](https://example.com/").append(i).append(").\n");
            text.append("- elemento uno\n");
            text.append("- [ ] tarea pendiente\n");
            text.append("> una cita breve\n");
            text.append("~~tachado~~ y más texto de relleno para la línea.\n");
            text.append("```java\n");
            text.append("int x = ").append(i).append(";\n");
            text.append("```\n");
            text.append("---\n");
        }
        return text.toString();
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void deleteTree(Path root) throws IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        }
    }

    // ── Informe ─────────────────────────────────────────────────────

    private static void add(String group, String label, double millis) {
        TABLE.add(new String[]{group, label, String.format(Locale.ROOT, "%.1f", millis)});
    }

    private static void print() {
        System.out.println("UiPerfCheck: mediana en ms (" + WARMUPS + " calentamientos, " + REPS + " repeticiones)");
        System.out.println("JDK " + System.getProperty("java.version") + ", " + System.getProperty("os.name"));
        for (String[] row : TABLE) {
            System.out.println(String.format(Locale.ROOT, "  (%s) %-64s %9s ms", row[0], row[1], row[2]));
        }
        System.out.println("OK UiPerfCheck");
    }
}
