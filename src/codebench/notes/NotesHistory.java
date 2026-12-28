package codebench.notes;

import java.util.ArrayList;
import java.util.List;

/**
 * Historial de deshacer de una nota, por instantáneas de texto y cursor. La Edición no usa UndoManager: el resaltado
 * cambia atributos del documento, y el UndoManager reaplicaba ediciones antiguas sobre un árbol ya cambiado (commit
 * 898c00e de OnliCode). Agrupa la escritura contigua; un salto de línea abre un paso nuevo.
 *
 * <p>No es seguro para varios hilos: se usa desde el hilo de la interfaz.
 */
public final class NotesHistory {

    /** Estado guardado: el texto y la posición del cursor. */
    public static final class Snapshot {
        public final String text;
        public final int caret;

        Snapshot(String text, int caret) {
            this.text = text;
            this.caret = caret;
        }
    }

    private final int limit;
    private final List<Snapshot> undoSteps = new ArrayList<>();
    private final List<Snapshot> redoSteps = new ArrayList<>();
    /** Texto tras el último cambio anotado: el estado al que volvería el siguiente paso. */
    private String committed = "";
    private boolean known;
    private boolean lastInsert;
    private boolean lastNewline;
    private int lastEnd;

    /** @param limit número máximo de pasos de deshacer; los más antiguos se descartan */
    public NotesHistory(int limit) {
        this.limit = limit;
    }

    /** Empieza de cero con el texto con que se abre la nota. Borra todos los pasos. */
    public void reset(String text) {
        undoSteps.clear();
        redoSteps.clear();
        committed = text;
        known = false;
    }

    /**
     * Anota un cambio del usuario ya aplicado al texto. {@code offset} y {@code length} describen el cambio:
     * insertado o borrado. {@code newline} indica si lo insertado tiene un salto de línea. {@code textAfter} es el
     * texto resultante.
     */
    public void change(boolean insert, int offset, int length, boolean newline, String textAfter) {
        boolean continues = known && !lastNewline && !newline && lastInsert == insert
                && (insert ? offset == lastEnd : offset == lastEnd || offset == lastEnd - 1);
        if (!continues) {
            undoSteps.add(new Snapshot(committed, offset));
            if (undoSteps.size() > limit) {
                undoSteps.remove(0);
            }
            redoSteps.clear();
        }
        known = true;
        lastInsert = insert;
        lastNewline = newline;
        lastEnd = insert ? offset + length : offset;
        committed = textAfter;
    }

    /**
     * Anota un cambio que cuenta como un solo paso aunque sean varias ediciones del documento, como una casilla que
     * se borra y se vuelve a escribir. {@code textAfter} es el texto resultante; {@code caret}, el cursor de antes.
     */
    public void record(String textAfter, int caret) {
        undoSteps.add(new Snapshot(committed, caret));
        if (undoSteps.size() > limit) {
            undoSteps.remove(0);
        }
        redoSteps.clear();
        committed = textAfter;
        known = false;
    }

    /**
     * Vuelve al paso anterior. {@code text} y {@code caret} son el estado actual, que queda para rehacer.
     *
     * @return el estado a restaurar, o null si no hay pasos
     */
    public Snapshot undo(String text, int caret) {
        if (undoSteps.isEmpty()) {
            return null;
        }
        Snapshot previous = undoSteps.remove(undoSteps.size() - 1);
        redoSteps.add(new Snapshot(text, caret));
        committed = previous.text;
        known = false;
        return previous;
    }

    /**
     * Rehace el paso deshecho. {@code text} y {@code caret} son el estado actual, que queda para deshacer.
     *
     * @return el estado a restaurar, o null si no hay pasos que rehacer
     */
    public Snapshot redo(String text, int caret) {
        if (redoSteps.isEmpty()) {
            return null;
        }
        Snapshot next = redoSteps.remove(redoSteps.size() - 1);
        undoSteps.add(new Snapshot(text, caret));
        committed = next.text;
        known = false;
        return next;
    }
}
