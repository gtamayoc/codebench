package codebench.ui;

import codebench.storage.OnliCodeState;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Cabecera del panel de Notas en una sola fila y barra de formato opcional:
 * <ul>
 *   <li>Las pestañas y los modos (Editar, Dividida, Vista previa) con «⋯» comparten fila; no hay rótulo «Notas».</li>
 *   <li>A anchos estrechos los modos no se recortan: se desplazan las pestañas.</li>
 *   <li>La barra de formato empieza oculta en un proyecto nuevo, se activa y se desactiva, y queda guardada por
 *       proyecto.</li>
 * </ul>
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.NotesHeaderCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class NotesHeaderCheck {

    public static void main(String[] args) throws Exception {
        Path workspace = Files.createTempDirectory("notes-header-ws-");
        Path projectA = Files.createDirectories(workspace.resolve("a"));
        Path projectB = Files.createDirectories(workspace.resolve("b"));
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    run(workspace, projectA, projectB);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            try (Stream<Path> files = Files.walk(workspace)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        System.out.println("OK NotesHeaderCheck");
    }

    private static void run(Path workspace, Path projectA, Path projectB) throws Exception {
        Theme.install();
        OnliCodeState state = new OnliCodeState(workspace);

        NotesPanel panel = new NotesPanel(projectA, state, null);
        panel.load();
        expect(!panel.formatBarVisible(), "un proyecto nuevo abre Notas con la barra de formato oculta");

        for (int width : new int[] {720, 480, 330}) {
            panel.setSize(width, 320);
            UiPerfCheck.layoutTree(panel);
            singleRow(panel, width);
        }

        // Al ancho mínimo que le da PanelDock, la fila muestra la pestaña y su «+» completos, sin barra de desplazamiento.
        panel.setSize(PanelDock.NOTES_MIN_WIDTH, 320);
        UiPerfCheck.layoutTree(panel);
        NotesTabs strip = (NotesTabs) find(panel, c -> c instanceof NotesTabs);
        int needed = strip.getViewport().getView().getPreferredSize().width;
        expect(needed >= 80 && strip.getWidth() >= needed,
                "a " + PanelDock.NOTES_MIN_WIDTH + " px caben la pestaña y el «+» (" + strip.getWidth() + " de "
                        + needed + ")");
        expect(!strip.getHorizontalScrollBar().isVisible(), "a " + PanelDock.NOTES_MIN_WIDTH + " px no hace falta desplazar");
        panel.setSize(330, 320);
        UiPerfCheck.layoutTree(panel);

        setFormatBar(panel, true);
        expect(panel.formatBarVisible(), "la barra se muestra al activarla");
        expect(state.getPanelPrefs(projectA.toString()).isFormatBarVisible(), "la preferencia queda en el estado");
        UiPerfCheck.layoutTree(panel);
        FormatBar bar = (FormatBar) find(panel, c -> c instanceof FormatBar);
        expect(bar != null && bar.isVisible() && bar.getHeight() > 0, "la barra de formato ocupa su sitio");
        singleRow(panel, 330);

        // Se guarda por proyecto y lo guardado se respeta al volver a abrir.
        state.save();
        OnliCodeState reopened = new OnliCodeState(workspace);
        NotesPanel again = new NotesPanel(projectA, reopened, null);
        expect(again.formatBarVisible(), "el proyecto se abre tal como se cerró");
        NotesPanel other = new NotesPanel(projectB, reopened, null);
        expect(!other.formatBarVisible(), "otro proyecto abre con la barra oculta");

        setFormatBar(panel, false);
        expect(!panel.formatBarVisible(), "la barra se oculta al desactivarla");
        expect(!state.getPanelPrefs(projectA.toString()).isFormatBarVisible(), "y la preferencia lo recuerda");
        singleRow(panel, 330);

        for (NotesPanel p : new NotesPanel[] {panel, again, other}) {
            p.stopAutosave();
        }
    }

    /** Pestañas y modos comparten fila, no hay rótulo «Notas» y nada se sale del panel. */
    private static void singleRow(NotesPanel panel, int width) {
        NotesTabs tabs = (NotesTabs) find(panel, c -> c instanceof NotesTabs);
        List<ToggleChip> chips = new ArrayList<>();
        collect(panel, ToggleChip.class, chips);
        expect(tabs != null && chips.size() == 3, "debe haber una franja de pestañas y tres modos");

        Rectangle strip = bounds(tabs, panel);
        OptionsButton options = (OptionsButton) find(panel, c -> c instanceof OptionsButton);
        expect(options != null, "debe haber un botón «⋯»");
        List<Component> controls = new ArrayList<>(chips);
        controls.add(options);
        for (Component control : controls) {
            Rectangle r = bounds(control, panel);
            expect(r.y >= strip.y && r.y + r.height <= strip.y + strip.height,
                    "a " + width + " px, " + control.getClass().getSimpleName() + " (y=" + r.y + ", alto=" + r.height
                            + ") debe estar en la fila de pestañas (y=" + strip.y + ", alto=" + strip.height + ")");
            expect(r.x >= 0 && r.x + r.width <= width,
                    "a " + width + " px, " + control.getClass().getSimpleName() + " no debe recortarse (x=" + r.x
                            + ", ancho=" + r.width + ")");
            expect(r.width >= control.getPreferredSize().width,
                    "a " + width + " px, " + control.getClass().getSimpleName() + " mantiene su ancho (" + r.width
                            + " frente a " + control.getPreferredSize().width + ")");
        }
        expect(strip.x + strip.width <= bounds(chips.get(0), panel).x + 1,
                "las pestañas terminan donde empiezan los modos, sin solaparse (" + width + " px)");
        expect(find(panel, c -> c instanceof JLabel && "Notas".equals(((JLabel) c).getText())) == null
                        && find(panel, c -> c instanceof JLabel && "Notes".equals(((JLabel) c).getText())) == null,
                "no hay rótulo «Notas»");

        // Entre la fila y el contenido no hay otra fila de cabecera.
        Component body = find(panel, c -> c instanceof Container && ((Container) c).getParent() == panel
                && c != tabs.getParent() && c.getY() > 0 && c.getHeight() > 100);
        expect(body != null && body.getY() == strip.y + strip.height,
                "el contenido empieza justo debajo de la fila (" + (body == null ? "?" : body.getY()) + " frente a "
                        + (strip.y + strip.height) + ")");
    }

    private static void setFormatBar(NotesPanel panel, boolean visible) throws Exception {
        Method method = NotesPanel.class.getDeclaredMethod("setFormatBarVisible", boolean.class);
        method.setAccessible(true);
        method.invoke(panel, visible);
    }

    private static Rectangle bounds(Component component, Component ancestor) {
        Point origin = SwingUtilities.convertPoint(component.getParent(), component.getLocation(), ancestor);
        return new Rectangle(origin.x, origin.y, component.getWidth(), component.getHeight());
    }

    private static Component find(Component component, Predicate<Component> predicate) {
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
