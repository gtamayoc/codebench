package codebench.ui;

import codebench.notes.MarkdownSpans;
import javax.swing.text.AttributeSet;
import javax.swing.text.Element;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * Pinta el resaltado de Markdown en el documento de la Edición, con los colores de {@link NotesPalette}. Solo cambia
 * atributos de carácter: el texto, el cursor y el historial de deshacer no se tocan.
 */
final class MarkdownStyler {

    private MarkdownStyler() {
    }

    /** Vuelve a pintar el documento entero: primero el texto base, sin estilos, y luego cada rango encontrado. */
    static void apply(StyledDocument doc, NotesPalette palette) {
        String text = text(doc);
        if (text.isEmpty()) {
            return;
        }
        doc.setCharacterAttributes(0, text.length(), base(palette), true);
        paint(doc, palette, MarkdownSpans.find(text));
    }

    /**
     * Vuelve a pintar solo lo que pudo cambiar tras editar el tramo {@code [from, to)} de un documento que ya estaba
     * pintado con esta paleta. El resultado es idéntico al de {@link #apply}. Los únicos elementos que cruzan líneas
     * son los bloques de código, así que se vuelve a analizar desde la primera línea tocada (o desde el principio del
     * bloque que la contiene, que se lee del fondo ya aplicado) hasta la primera línea siguiente en la que el análisis
     * nuevo y el antiguo coinciden en no estar dentro de ningún bloque.
     */
    static void applyEdited(StyledDocument doc, NotesPalette palette, int from, int to) {
        String text = text(doc);
        int length = text.length();
        if (length == 0) {
            return;
        }
        int changeStart = Math.max(0, Math.min(from, length));
        int changeEnd = Math.max(changeStart, Math.min(to, length));
        if (changeEnd - changeStart > length / 2) {
            apply(doc, palette);
            return;
        }
        int start = text.lastIndexOf('\n', changeStart - 1) + 1;
        int newline = text.indexOf('\n', changeEnd);
        int lineEnd = newline < 0 ? length : newline;
        while (start > 0 && inCodeBlock(doc, start - 1, palette)) {
            start = text.lastIndexOf('\n', doc.getCharacterElement(start - 1).getStartOffset() - 1) + 1;
        }
        MarkdownSpans.Region region = MarkdownSpans.find(text, start, lineEnd,
                at -> !inCodeBlock(doc, at, palette));
        doc.setCharacterAttributes(start, region.end - start, base(palette), true);
        paint(doc, palette, region.spans);
    }

    private static void paint(StyledDocument doc, NotesPalette palette, java.util.List<MarkdownSpans.Span> spans) {
        for (MarkdownSpans.Span span : spans) {
            if (span.end > span.start) {
                doc.setCharacterAttributes(span.start, span.end - span.start, attributes(span.kind, palette), false);
            }
        }
    }

    /** Si el carácter quedó pintado con el fondo de un bloque de código. Solo los bloques lo tienen en un salto de línea. */
    private static boolean inCodeBlock(StyledDocument doc, int offset, NotesPalette palette) {
        Element leaf = doc.getCharacterElement(offset);
        AttributeSet attributes = leaf.getAttributes();
        return attributes.isDefined(StyleConstants.Background)
                && palette.codeBg().equals(StyleConstants.getBackground(attributes));
    }

    private static String text(StyledDocument doc) {
        try {
            return doc.getText(0, doc.getLength());
        } catch (BadLocationException e) {
            throw new IllegalStateException("Rango fuera del documento", e);
        }
    }

    /** Texto sin Markdown: color de lectura y ningún estilo. */
    private static AttributeSet base(NotesPalette palette) {
        SimpleAttributeSet attributes = new SimpleAttributeSet();
        StyleConstants.setForeground(attributes, palette.text());
        return attributes;
    }

    private static AttributeSet attributes(MarkdownSpans.Kind kind, NotesPalette palette) {
        SimpleAttributeSet attributes = new SimpleAttributeSet();
        switch (kind) {
            case HEADING:
            case BOLD:
                StyleConstants.setForeground(attributes, palette.heading());
                StyleConstants.setBold(attributes, true);
                break;
            case ITALIC:
                StyleConstants.setItalic(attributes, true);
                break;
            case STRIKE:
                StyleConstants.setForeground(attributes, palette.muted());
                StyleConstants.setStrikeThrough(attributes, true);
                break;
            case CODE:
            case CODE_BLOCK:
                StyleConstants.setBackground(attributes, palette.codeBg());
                StyleConstants.setFontFamily(attributes, Theme.MONO.getFamily());
                break;
            case LINK:
                StyleConstants.setForeground(attributes, palette.link());
                break;
            case QUOTE:
                StyleConstants.setForeground(attributes, palette.muted());
                break;
            case RULE:
                StyleConstants.setForeground(attributes, palette.rule());
                break;
            case LIST_MARK:
            case TASK_BOX:
                StyleConstants.setForeground(attributes, palette.caret());
                break;
            default:
                throw new IllegalArgumentException("Tipo de rango sin color: " + kind);
        }
        return attributes;
    }
}
