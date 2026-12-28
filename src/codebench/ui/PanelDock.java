package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import java.awt.BorderLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.function.Supplier;

/**
 * Reparto del espacio de OnliCode: el Explorador a la izquierda y, a la derecha, el Editor sobre las Notas y la
 * Consola. Muestra y oculta cada panel en un solo evento: cambia visibilidad, grosor y posición de los divisores
 * antes de devolver el control, de modo que Swing valida una única vez. Las Notas se construyen la primera vez que
 * se muestran: un proyecto que las tiene ocultas no paga su coste al abrir.
 */
final class PanelDock {

    enum Panel { EXPLORER, NOTES, CONSOLE }

    static final int EXPLORER_WIDTH = 240;
    private static final int SIDE_DIVIDER = 4;
    private static final int BOTTOM_DIVIDER = 6;
    private static final int BETWEEN_DIVIDER = 4;
    /** Parte del alto que se queda el Editor al mostrar el panel inferior por primera vez. */
    private static final double EDITOR_SHARE = 0.65;
    /** Parte del ancho que se queda Notas cuando Consola también está visible. */
    private static final double NOTES_SHARE = 0.4;
    /**
     * Ancho mínimo de Notas: los controles de su cabecera (modos y «⋯», 250 px) más una pestaña con su «+» (95 px).
     * Por debajo, el nombre de la nota se recorta y «+» queda fuera de la vista.
     */
    static final int NOTES_MIN_WIDTH = 345;
    /** Ancho que se intenta dejar a la Consola al repartir, aunque Notas pida más; cede solo si no cabe. */
    private static final int CONSOLE_FLOOR = 120;
    /** Mínimo que debe quedar a cada lado para fiarse de una posición guardada. */
    private static final int MARGIN = 60;

    private final JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
    private final JSplitPane editorAndBottom = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
    private final JSplitPane bottomSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
    private final JPanel bottomPanel = new JPanel(new BorderLayout());
    private final JComponent explorer;
    private final Card notesCard = new Card();
    private final Card consoleCard = new Card();
    private final Supplier<? extends JComponent> notesFactory;

    private boolean explorerVisible;
    private boolean notesVisible;
    private boolean consoleVisible;
    private boolean notesBuilt;
    private Runnable onChange = () -> {};

    private int savedExplorerWidth = EXPLORER_WIDTH;
    private int savedEditorBottom = -1;
    private int savedBottomSplit = -1;
    /** Posiciones que aún no se pudieron calcular porque el reparto no tenía tamaño todavía. */
    private boolean pendingBottom;
    private boolean pendingBetween;

    PanelDock(JComponent explorer, JComponent editor, Supplier<? extends JComponent> notesFactory,
              JComponent console, boolean explorerVisible, boolean notesVisible, boolean consoleVisible) {
        this.explorer = explorer;
        this.notesFactory = notesFactory;
        this.explorerVisible = explorerVisible;
        this.notesVisible = notesVisible;
        this.consoleVisible = consoleVisible;
        consoleCard.setBody(console);

        notesCard.setMinimumWidth(NOTES_MIN_WIDTH);
        bottomPanel.setOpaque(false);
        bottomPanel.add(bottomSplit, BorderLayout.CENTER);
        style(bottomSplit, 0.4);
        bottomSplit.setLeftComponent(notesCard);
        bottomSplit.setRightComponent(consoleCard);

        style(editorAndBottom, 0.65);
        editorAndBottom.setTopComponent(editor);
        editorAndBottom.setBottomComponent(bottomPanel);

        style(mainSplit, 0);
        // Un divisor horizontal junto al editor reajusta el texto en cada evento si el arrastre es continuo
        // (43,7 ms por evento con 5.000 líneas, ver tasks/ui-ux-linea-base.md): se arrastra un contorno y el editor
        // se reajusta una sola vez al soltar. Los divisores verticales cuestan 2,8 ms y siguen siendo continuos.
        mainSplit.setContinuousLayout(false);
        mainSplit.setLeftComponent(explorer);
        mainSplit.setRightComponent(editorAndBottom);
        mainSplit.setDividerLocation(EXPLORER_WIDTH);

        ComponentAdapter resized = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                placePending();
            }
        };
        editorAndBottom.addComponentListener(resized);

        if (notesVisible) {
            buildNotes();
        }
        pendingBottom = true;
        pendingBetween = true;
        apply();
    }

    private static void style(JSplitPane split, double resizeWeight) {
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(Theme.BACKGROUND);
        split.setContinuousLayout(true);
        split.setResizeWeight(resizeWeight);
    }

    /** El reparto completo, para colocarlo en la ventana. */
    JComponent component() {
        return mainSplit;
    }

    void setOnChange(Runnable listener) {
        this.onChange = listener == null ? () -> {} : listener;
    }

    boolean isVisible(Panel panel) {
        switch (panel) {
            case EXPLORER:
                return explorerVisible;
            case NOTES:
                return notesVisible;
            default:
                return consoleVisible;
        }
    }

    boolean isNotesBuilt() {
        return notesBuilt;
    }

    void toggle(Panel panel) {
        setVisible(panel, !isVisible(panel));
    }

    void setVisible(Panel panel, boolean visible) {
        if (isVisible(panel) == visible) {
            return;
        }
        rememberPositions();
        boolean bottomWasVisible = notesVisible || consoleVisible;
        switch (panel) {
            case EXPLORER:
                explorerVisible = visible;
                break;
            case NOTES:
                notesVisible = visible;
                if (visible) {
                    buildNotes();
                }
                break;
            default:
                consoleVisible = visible;
                break;
        }
        boolean bottomIsVisible = notesVisible || consoleVisible;
        pendingBottom = bottomIsVisible && !bottomWasVisible;
        // Mostrar u ocultar Notas o Consola cambia cómo se reparten el ancho: el divisor entre ellas se recoloca.
        pendingBetween = panel != Panel.EXPLORER;
        apply();
        onChange.run();
    }

    private void buildNotes() {
        if (!notesBuilt) {
            notesCard.setBody(notesFactory.get());
            notesBuilt = true;
        }
    }

    /** Anota dónde están los divisores antes de ocultar algo, para devolverlos a su sitio al mostrarlo. */
    private void rememberPositions() {
        if (explorerVisible) {
            int location = mainSplit.getDividerLocation();
            if (location > 0) {
                savedExplorerWidth = location;
            }
        }
        if (notesVisible || consoleVisible) {
            int location = editorAndBottom.getDividerLocation();
            if (location > 0) {
                savedEditorBottom = location;
            }
        }
        if (notesVisible && consoleVisible) {
            int location = bottomSplit.getDividerLocation();
            if (location > 0) {
                savedBottomSplit = location;
            }
        }
    }

    /** Aplica el estado completo de una vez: visibilidad, grosor de los divisores y posiciones. */
    private void apply() {
        boolean bottomIsVisible = notesVisible || consoleVisible;
        explorer.setVisible(explorerVisible);
        mainSplit.setDividerSize(explorerVisible ? SIDE_DIVIDER : 0);
        if (explorerVisible) {
            mainSplit.setDividerLocation(savedExplorerWidth > 0 ? savedExplorerWidth : EXPLORER_WIDTH);
        }
        bottomPanel.setVisible(bottomIsVisible);
        editorAndBottom.setDividerSize(bottomIsVisible ? BOTTOM_DIVIDER : 0);
        notesCard.setVisible(notesVisible);
        consoleCard.setVisible(consoleVisible);
        bottomSplit.setDividerSize(notesVisible && consoleVisible ? BETWEEN_DIVIDER : 0);
        placePending();
    }

    /** Coloca los divisores que dependen del tamaño. Si aún no hay tamaño, lo hará el primer cambio de tamaño. */
    private void placePending() {
        int width = editorAndBottom.getWidth();
        int height = editorAndBottom.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        if (pendingBottom && (notesVisible || consoleVisible)) {
            int location = savedEditorBottom > 0 && savedEditorBottom < height - MARGIN
                    ? savedEditorBottom : (int) (height * EDITOR_SHARE);
            editorAndBottom.setDividerLocation(location);
        }
        pendingBottom = false;
        if (pendingBetween) {
            if (notesVisible && consoleVisible) {
                int location = savedBottomSplit > 0 && savedBottomSplit < width - MARGIN
                        ? savedBottomSplit : (int) (width * NOTES_SHARE);
                bottomSplit.setDividerLocation(notesWidth(width, location));
            } else if (notesVisible) {
                bottomSplit.setDividerLocation(width);
            } else if (consoleVisible) {
                bottomSplit.setDividerLocation(0);
            }
        }
        pendingBetween = false;
    }

    /**
     * Ancho que se da a Notas cuando comparte el panel inferior con la Consola: el pedido, sin bajar de su mínimo y
     * sin quitar a la Consola más de lo necesario. Si ambos no caben, gana el mínimo de Notas.
     */
    static int notesWidth(int available, int wanted) {
        int most = Math.max(NOTES_MIN_WIDTH, available - BETWEEN_DIVIDER - CONSOLE_FLOOR);
        return Math.max(NOTES_MIN_WIDTH, Math.min(wanted, most));
    }

    // ── Para las comprobaciones sin ventana ─────────────────────────

    JSplitPane mainSplitForTest() {
        return mainSplit;
    }

    JSplitPane editorAndBottomForTest() {
        return editorAndBottom;
    }

    JSplitPane bottomSplitForTest() {
        return bottomSplit;
    }
}
