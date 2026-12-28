package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.Session;

import javax.swing.AbstractButton;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Paneles de Leet sin ventana:
 * <ul>
 *   <li>Problema: una sola fila de pestañas (Enunciado, Restricciones, Notas, Firma) a 300 px en español e inglés, sin
 *       recortes; la vista previa es un alternador dentro de cada texto y vuelve a escribir al cargar otra sesión.</li>
 *   <li>Pie del editor: solo estado de compilación, botón al primer error y «Ln, Col»; sin constantes sin función.</li>
 * </ul>
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.LeetPanelsCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class LeetPanelsCheck {

    /** Ancho del panel Problema a 820×540: el de LEFT_PANEL_WIDTH de MainWindow. */
    private static final int PROBLEM_WIDTH = 300;

    public static void main(String[] args) throws Exception {
        String original = Texts.getLanguage();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    for (String language : new String[] {"es", "en"}) {
                        Texts.setLanguage(language);
                        Theme.install();
                        problemTabs(language);
                        previews(language);
                        footer(language);
                    }
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            Texts.setLanguage(original);
        }
        System.out.println("OK LeetPanelsCheck");
    }

    private static void problemTabs(String language) {
        ProblemPanel panel = new ProblemPanel();
        panel.setSize(PROBLEM_WIDTH, 500);
        UiPerfCheck.layoutTree(panel);
        JTabbedPane tabs = (JTabbedPane) find(panel, c -> c instanceof JTabbedPane);
        expect(tabs != null, language + ": debe haber pestañas");
        String[] expected = {Texts.get("leet.statement"), Texts.get("leet.constraints"), Texts.get("leet.notes"),
                Texts.get("leet.signature")};
        expect(tabs.getTabCount() == expected.length, language + ": cuatro pestañas, hay " + tabs.getTabCount());
        for (int i = 0; i < expected.length; i++) {
            expect(expected[i].equals(tabs.getTitleAt(i)), language + ": la pestaña " + i + " es «" + expected[i] + "»");
        }
        expect(tabs.getTabRunCount() == 1, language + ": una sola fila de pestañas, hay " + tabs.getTabRunCount());
        int y = tabs.getBoundsAt(0).y;
        int end = 0;
        for (int i = 0; i < tabs.getTabCount(); i++) {
            Rectangle r = tabs.getBoundsAt(i);
            expect(r.y == y, language + ": «" + tabs.getTitleAt(i) + "» está en la misma fila (y=" + r.y + ")");
            expect(r.x >= end, language + ": «" + tabs.getTitleAt(i) + "» no se solapa (x=" + r.x + ", antes " + end + ")");
            end = r.x + r.width;
        }
        expect(end <= PROBLEM_WIDTH, language + ": las pestañas caben en " + PROBLEM_WIDTH + " px (terminan en " + end + ")");
        // Cada título cabe entero en su pestaña.
        for (int i = 0; i < tabs.getTabCount(); i++) {
            int text = tabs.getFontMetrics(tabs.getFont()).stringWidth(tabs.getTitleAt(i));
            expect(tabs.getBoundsAt(i).width > text, language + ": «" + tabs.getTitleAt(i) + "» cabe en su pestaña");
        }
    }

    private static void previews(String language) throws Exception {
        ProblemPanel panel = new ProblemPanel();
        panel.setSize(PROBLEM_WIDTH, 500);
        Session session = new Session("s1", "Two Sum", "solve", "", 0, 0);
        session.statement = "# Titulo\n\nTexto del **enunciado**";
        session.constraints = "- limite uno\n- limite dos";
        session.notes = "nota *propia*";
        panel.load(session);

        List<AbstractButton> toggles = new ArrayList<>();
        collect(panel, AbstractButton.class, toggles);
        toggles.removeIf(b -> !Texts.get("leet.preview").equals(b.getText()));
        expect(toggles.size() == 3, language + ": un alternador de vista previa por texto (enunciado, restricciones, notas)");
        String[] fields = {"statement", "constraints", "notes"};
        String[] mustContain = {"enunciado", "limite dos", "propia"};
        for (int i = 0; i < toggles.size(); i++) {
            AbstractButton toggle = toggles.get(i);
            JTextArea area = (JTextArea) field(panel, fields[i]);
            expect(!toggle.isSelected(), language + ": " + fields[i] + " empieza escribiendo");
            toggle.doClick();
            JEditorPane view = (JEditorPane) find(toggle.getParent(), c -> c instanceof JEditorPane);
            expect(view != null && view.getText().contains(mustContain[i]),
                    language + ": la vista previa de " + fields[i] + " muestra su texto");
            expect(view.getText().toLowerCase().contains("<") && !view.getText().contains("**"),
                    language + ": la vista previa de " + fields[i] + " está interpretada");
            expect(area.getText().contains(mustContain[i]), language + ": el texto no se pierde");
        }
        panel.load(new Session("s2", "Otro", "solve", "", 0, 0));
        for (AbstractButton toggle : toggles) {
            expect(!toggle.isSelected(), language + ": al cargar otra sesión vuelve a escribir");
        }
    }

    private static void footer(String language) {
        int[] firstErrors = {0};
        EditorFooter footer = new EditorFooter(() -> firstErrors[0]++);
        footer.setSize(900, 24);
        UiPerfCheck.layoutTree(footer);

        List<JLabel> labels = new ArrayList<>();
        collect(footer, JLabel.class, labels);
        List<AbstractButton> buttons = new ArrayList<>();
        collect(footer, AbstractButton.class, buttons);
        expect(labels.size() == 2, language + ": el pie solo tiene estado de compilación y posición, hay " + labels.size());
        expect(buttons.size() == 1, language + ": el pie solo tiene el botón de primer error, hay " + buttons.size());

        for (JLabel label : labels) {
            String text = label.getText();
            for (String banned : new String[] {"UTF-8", "LF", "|", "Espacios", "Spaces"}) {
                expect(!text.contains(banned), language + ": el pie no debe mostrar «" + banned + "» (" + text + ")");
            }
        }
        expect(labels.stream().anyMatch(l -> l.getText().equals("Ln 1, Col 1")), language + ": posición inicial");
        footer.setCaret(12, 7);
        expect(labels.stream().anyMatch(l -> l.getText().equals("Ln 12, Col 7")), language + ": la posición se actualiza");
        expect(labels.stream().anyMatch(l -> l.getText().equals(Texts.get("editor.notCompiled"))),
                language + ": estado inicial «sin compilar»");

        AbstractButton errorButton = buttons.get(0);
        expect(!errorButton.isVisible(), language + ": sin errores no hay botón");
        footer.setStatus(StateIcon.ERROR, Texts.get("status.compileError"), 2);
        expect(errorButton.isVisible() && errorButton.getText().contains("2"), language + ": con errores, botón con su cuenta");
        errorButton.doClick();
        expect(firstErrors[0] == 1, language + ": el botón lleva al primer error");
        footer.setStatus(StateIcon.OK, Texts.get("editor.compiled"), 0);
        expect(!errorButton.isVisible(), language + ": al compilar bien desaparece el botón");
        expect(labels.stream().anyMatch(l -> l.getText().equals(Texts.get("editor.compiled"))), language + ": «compilado»");
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Component find(Component component, java.util.function.Predicate<Component> predicate) {
        if (predicate.test(component)) {
            return component;
        }
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                Component match = find(child, predicate);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static <T extends Component> void collect(Component component, Class<T> type, List<T> found) {
        if (type.isInstance(component)) {
            found.add(type.cast(component));
        }
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                collect(child, type, found);
            }
        }
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
