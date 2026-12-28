package codebench.ui;

/**
 * Tramo del documento que cambió desde la última vez que se resaltó, en las coordenadas actuales del documento.
 * Sigue las inserciones y los borrados: tras cada uno, el tramo se desplaza y crece lo justo para cubrir lo nuevo.
 * Un tramo de longitud cero es válido: marca el punto donde se borró texto.
 */
public final class DirtyRange {

    private int from = -1;
    private int to = -1;

    public boolean isEmpty() {
        return from < 0;
    }

    /** Principio del tramo (incluido). Solo vale si {@link #isEmpty()} es falso. */
    public int from() {
        return from;
    }

    /** Final del tramo (excluido). Solo vale si {@link #isEmpty()} es falso. */
    public int to() {
        return to;
    }

    public void clear() {
        from = -1;
        to = -1;
    }

    /** Se insertaron {@code length} caracteres en {@code offset}. */
    public void inserted(int offset, int length) {
        if (isEmpty()) {
            from = offset;
            to = offset + length;
            return;
        }
        int shiftedFrom = from >= offset ? from + length : from;
        int shiftedTo = to > offset ? to + length : to;
        from = Math.min(shiftedFrom, offset);
        to = Math.max(shiftedTo, offset + length);
    }

    /** Se borraron {@code length} caracteres desde {@code offset}. */
    public void removed(int offset, int length) {
        if (isEmpty()) {
            from = offset;
            to = offset;
            return;
        }
        from = Math.min(afterRemoval(from, offset, length), offset);
        to = Math.max(afterRemoval(to, offset, length), offset);
    }

    private static int afterRemoval(int position, int offset, int length) {
        if (position <= offset) {
            return position;
        }
        return position >= offset + length ? position - length : offset;
    }
}
