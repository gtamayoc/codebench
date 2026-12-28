package codebench.ui;

import java.awt.Color;

/**
 * Colores del contenido de las notas (editor y Vista previa): fondo oscuro ({@link #DARK}, el
 * predeterminado) y fondo claro ({@link #LIGHT}). No afectan al resto de la ventana, que sigue
 * usando {@link Theme}.
 *
 * <p>Las instancias son inmutables. En {@code DARK}, cada color que coincide con una constante de
 * {@link Theme} reutiliza esa constante. Los valores vienen de la tabla «Paleta» de
 * {@code tasks/prd-notas-markdown.md}.
 */
public final class NotesPalette {

    public static final NotesPalette DARK = new NotesPalette(
            Theme.SURFACE,        // BG
            Theme.TEXT,           // TEXT
            Theme.ON_ACCENT,  // HEADING
            Theme.TEXT_MUTED,  // MUTED
            Theme.ACCENT_TEXT,    // LINK
            Theme.SURFACE_HIGH,   // CODE_BG
            Theme.SELECTION,      // SELECTION
            Theme.ACCENT,         // CARET
            Theme.OUTLINE,        // RULE
            Theme.ERROR_TEXT);    // ERROR

    public static final NotesPalette LIGHT = new NotesPalette(
            new Color(0xFFFFFF),  // BG
            new Color(0x24292F),  // TEXT
            new Color(0x111214),  // HEADING
            new Color(0x57606A),  // MUTED
            new Color(0x2F5F94),  // LINK
            new Color(0xF1F3F5),  // CODE_BG
            new Color(0xCFE3FA),  // SELECTION
            new Color(0x3D6DA4),  // CARET
            new Color(0xD8DCE1),  // RULE
            new Color(0xCF222E)); // ERROR

    private final Color bg;
    private final Color text;
    private final Color heading;
    private final Color muted;
    private final Color link;
    private final Color codeBg;
    private final Color selection;
    private final Color caret;
    private final Color rule;
    private final Color error;

    private NotesPalette(Color bg, Color text, Color heading, Color muted, Color link,
                         Color codeBg, Color selection, Color caret, Color rule, Color error) {
        this.bg = bg;
        this.text = text;
        this.heading = heading;
        this.muted = muted;
        this.link = link;
        this.codeBg = codeBg;
        this.selection = selection;
        this.caret = caret;
        this.rule = rule;
        this.error = error;
    }

    /** Fondo del contenido. */
    public Color bg() {
        return bg;
    }

    /** Texto de lectura. */
    public Color text() {
        return text;
    }

    /** Títulos y negrita. */
    public Color heading() {
        return heading;
    }

    /** Citas, tachado y sugerencias. */
    public Color muted() {
        return muted;
    }

    /** Enlaces. */
    public Color link() {
        return link;
    }

    /** Fondo del código en línea y en bloques. */
    public Color codeBg() {
        return codeBg;
    }

    /** Selección de texto. */
    public Color selection() {
        return selection;
    }

    /** Cursor y marcadores de lista y casillas. */
    public Color caret() {
        return caret;
    }

    /** Separadores y bordes de tabla. */
    public Color rule() {
        return rule;
    }

    /** Aviso de error en el área de texto. */
    public Color error() {
        return error;
    }
}
