package codebench.ui;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Comprueba PanelDock sin ventana: Notas se construye al mostrarse, cada cambio deja los paneles y divisores en su
 * sitio en un solo evento (sin un segundo paso diferido) y las posiciones guardadas vuelven al mostrar un panel.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.PanelDockCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class PanelDockCheck {

    private static final int WIDTH = 1100;
    private static final int HEIGHT = 600;

    private int notesBuilt;
    private int changes;
    private final JPanel explorer = new JPanel();
    private final JPanel editor = new JPanel();
    private final JPanel notes = new JPanel();
    private final JPanel console = new JPanel();
    private PanelDock dock;

    public static void main(String[] args) throws Exception {
        PanelDockCheck check = new PanelDockCheck();
        check.lazyNotes();
        check.oneEventPerChange();
        check.savedPositions();
        check.explorerToggle();
        check.dragModes();
        check.dividerMovesPerToggle();
        check.notesMinimumWidth();
        System.out.println("OK PanelDockCheck");
    }

    private void newDock(boolean explorerVisible, boolean notesVisible, boolean consoleVisible) {
        edt(() -> {
            notesBuilt = 0;
            changes = 0;
            dock = new PanelDock(explorer, editor, () -> {
                notesBuilt++;
                return notes;
            }, console, explorerVisible, notesVisible, consoleVisible);
            dock.setOnChange(() -> changes++);
            dock.component().setSize(WIDTH, HEIGHT);
        });
        settle();
    }

    /** Coloca el árbol y deja pasar los eventos pendientes, como haría la ventana al mostrarse. */
    private void settle() {
        layout();
        edt(() -> { });
        layout();
    }

    private void layout() {
        edt(() -> UiPerfCheck.layoutTree(dock.component()));
    }

    private static void edt(Runnable work) {
        Throwable[] failure = new Throwable[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    work.run();
                } catch (Throwable e) {
                    failure[0] = e;
                }
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (failure[0] instanceof Error) {
            throw (Error) failure[0];
        }
        if (failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
    }

    private void set(PanelDock.Panel panel, boolean visible) {
        edt(() -> dock.setVisible(panel, visible));
    }

    // ── Casos ───────────────────────────────────────────────────────

    /** Con Notas oculta no se construye; se construye una sola vez al mostrarla. */
    private void lazyNotes() {
        newDock(true, false, false);
        expect(notesBuilt == 0 && !dock.isNotesBuilt(), "Notas oculta al abrir no debe construirse");
        set(PanelDock.Panel.CONSOLE, true);
        set(PanelDock.Panel.CONSOLE, false);
        expect(notesBuilt == 0, "mostrar la Consola no debe construir Notas");
        set(PanelDock.Panel.NOTES, true);
        expect(notesBuilt == 1 && dock.isNotesBuilt(), "mostrar Notas la construye una vez");
        set(PanelDock.Panel.NOTES, false);
        set(PanelDock.Panel.NOTES, true);
        expect(notesBuilt == 1, "volver a mostrar Notas no debe construirla otra vez");

        newDock(true, true, false);
        expect(notesBuilt == 1, "Notas visible al abrir se construye en el arranque");
    }

    /** Un cambio de visibilidad deja la geometría final sin esperar a ningún evento posterior. */
    private void oneEventPerChange() {
        newDock(true, false, false);
        expect(editor.getHeight() == dock.editorAndBottomForTest().getHeight(),
                "sin panel inferior, el Editor debe ocupar todo el alto (" + editor.getHeight() + ")");
        int before = changes;
        set(PanelDock.Panel.CONSOLE, true);
        expect(changes == before + 1, "un cambio avisa una sola vez");
        set(PanelDock.Panel.CONSOLE, true);
        expect(changes == before + 1, "repetir el mismo estado no avisa");
        layout();
        int location = dock.editorAndBottomForTest().getDividerLocation();
        int expected = (int) (dock.editorAndBottomForTest().getHeight() * 0.65);
        expect(Math.abs(location - expected) <= 2, "el divisor del Editor debe quedar al 65 % (" + location + ")");
        int editorHeight = editor.getHeight();
        int consoleWidth = console.getWidth();
        settle();
        expect(editor.getHeight() == editorHeight && console.getWidth() == consoleWidth,
                "tras vaciar la cola no debe cambiar nada: no hay un segundo paso");
        expect(consoleWidth == dock.editorAndBottomForTest().getWidth(),
                "solo la Consola: debe ocupar todo el ancho (" + consoleWidth + ")");

        set(PanelDock.Panel.NOTES, true);
        layout();
        int between = dock.bottomSplitForTest().getDividerLocation();
        int width = dock.bottomSplitForTest().getWidth();
        // El 40 % de 856 px son 342, por debajo del mínimo de Notas (345): manda el mínimo.
        expect(width == 856 && between == 345,
                "Notas y Consola: el divisor debe quedar en 345, el mínimo de Notas (" + between + " de " + width + ")");
        int notesWidth = notes.getWidth();
        settle();
        expect(notes.getWidth() == notesWidth, "tras vaciar la cola, Notas no debe cambiar de ancho");

        set(PanelDock.Panel.CONSOLE, false);
        layout();
        expect(notes.getWidth() == dock.editorAndBottomForTest().getWidth(),
                "solo Notas: debe ocupar todo el ancho (" + notes.getWidth() + ")");
        set(PanelDock.Panel.NOTES, false);
        layout();
        expect(editor.getHeight() == dock.editorAndBottomForTest().getHeight(),
                "sin panel inferior, el Editor vuelve a ocupar todo el alto");
    }

    /** Al volver a mostrar un panel, el divisor está donde el usuario lo dejó. */
    private void savedPositions() {
        newDock(true, true, true);
        edt(() -> {
            dock.editorAndBottomForTest().setDividerLocation(300);
            dock.bottomSplitForTest().setDividerLocation(500);
        });
        layout();
        set(PanelDock.Panel.NOTES, false);
        set(PanelDock.Panel.CONSOLE, false);
        layout();
        set(PanelDock.Panel.NOTES, true);
        set(PanelDock.Panel.CONSOLE, true);
        layout();
        expect(dock.editorAndBottomForTest().getDividerLocation() == 300,
                "el divisor del Editor debe volver a 300, no a " + dock.editorAndBottomForTest().getDividerLocation());
        expect(dock.bottomSplitForTest().getDividerLocation() == 500,
                "el divisor Notas|Consola debe volver a 500, no a " + dock.bottomSplitForTest().getDividerLocation());
    }

    /** Solo el divisor horizontal junto al editor arrastra un contorno; los verticales siguen continuos. */
    private void dragModes() {
        newDock(true, true, true);
        expect(!dock.mainSplitForTest().isContinuousLayout(),
                "Explorador | editor debe arrastrar un contorno (un solo reajuste del editor al soltar)");
        expect(dock.editorAndBottomForTest().isContinuousLayout(), "Editor / panel inferior sigue continuo");
        expect(dock.bottomSplitForTest().isContinuousLayout(), "Notas | Consola sigue continuo");
    }

    /** Mostrar un panel recoloca cada divisor como mucho una vez: no hay relayouts en cadena. */
    private void dividerMovesPerToggle() {
        newDock(true, false, false);
        int[] moves = new int[2];
        dock.editorAndBottomForTest().addPropertyChangeListener("dividerLocation", e -> moves[0]++);
        dock.bottomSplitForTest().addPropertyChangeListener("dividerLocation", e -> moves[1]++);
        set(PanelDock.Panel.CONSOLE, true);
        layout();
        expect(moves[0] <= 1 && moves[1] <= 1,
                "mostrar la Consola mueve cada divisor como mucho una vez (" + moves[0] + ", " + moves[1] + ")");
        moves[0] = 0;
        moves[1] = 0;
        set(PanelDock.Panel.NOTES, true);
        layout();
        expect(moves[0] == 0 && moves[1] <= 1,
                "mostrar Notas con la Consola ya visible no mueve el divisor del Editor (" + moves[0] + ", " + moves[1] + ")");
    }

    /**
     * Notas nunca queda por debajo de 345 px (controles de la cabecera más una pestaña con su «+»): ni al repartir, ni
     * al reducir la ventana, ni al arrastrar el divisor, ni al volver a una posición guardada más estrecha.
     */
    private void notesMinimumWidth() {
        newDock(true, true, true);
        expect(notes.getWidth() >= 345, "a 1100 px Notas debe medir al menos 345 (" + notes.getWidth() + ")");

        // 780 px de ventana con el rail: el Editor y el panel inferior reciben 736 - 240 - 4 = 492 px.
        edt(() -> dock.component().setSize(736, HEIGHT));
        settle();
        int available = dock.bottomSplitForTest().getWidth();
        expect(available == 492, "el panel inferior debe medir 492 a 780 px de ventana (" + available + ")");
        expect(notes.getWidth() >= 345, "al reducir a 780 px Notas debe medir al menos 345 (" + notes.getWidth() + ")");
        expect(console.getWidth() >= 120, "la Consola conserva al menos 120 px (" + console.getWidth() + ")");

        newDock(true, true, true);
        edt(() -> dock.component().setSize(736, HEIGHT));
        settle();
        expect(notes.getWidth() >= 345, "abierto a 780 px Notas debe medir al menos 345 (" + notes.getWidth() + ")");
        expect(dock.bottomSplitForTest().getMinimumDividerLocation() >= 345,
                "el arrastre no puede dejar Notas por debajo de 345 (mínimo "
                        + dock.bottomSplitForTest().getMinimumDividerLocation() + ")");

        // Una posición guardada más estrecha que el mínimo se corrige al volver a mostrar los paneles.
        edt(() -> dock.bottomSplitForTest().setDividerLocation(100));
        layout();
        set(PanelDock.Panel.CONSOLE, false);
        set(PanelDock.Panel.CONSOLE, true);
        layout();
        expect(dock.bottomSplitForTest().getDividerLocation() >= 345,
                "una posición guardada de 100 debe volver a 345 como mínimo ("
                        + dock.bottomSplitForTest().getDividerLocation() + ")");

        // Con el ancho de sobra se respeta el reparto del 40 %.
        expect(PanelDock.notesWidth(1000, 400) == 400, "con espacio de sobra se respeta lo pedido");
        expect(PanelDock.notesWidth(1000, 200) == 345, "lo pedido por debajo del mínimo sube a 345");
        expect(PanelDock.notesWidth(1000, 990) == 876, "la Consola conserva 120 px: 1000 - 4 - 120");
        expect(PanelDock.notesWidth(400, 160) == 345, "si no caben ambos, gana el mínimo de Notas");
    }

    private void explorerToggle() {
        newDock(true, false, false);
        expect(explorer.getWidth() == PanelDock.EXPLORER_WIDTH,
                "el Explorador debe medir " + PanelDock.EXPLORER_WIDTH + " (" + explorer.getWidth() + ")");
        edt(() -> dock.mainSplitForTest().setDividerLocation(320));
        layout();
        set(PanelDock.Panel.EXPLORER, false);
        layout();
        JComponent right = (JComponent) dock.mainSplitForTest().getRightComponent();
        expect(right.getX() == 0 && right.getWidth() == WIDTH,
                "sin Explorador, el Editor debe ocupar todo el ancho (x=" + right.getX() + ", ancho=" + right.getWidth() + ")");
        set(PanelDock.Panel.EXPLORER, true);
        layout();
        expect(explorer.getWidth() == 320, "el Explorador debe volver a 320 (" + explorer.getWidth() + ")");
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
