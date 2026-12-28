package codebench.ui;

import codebench.i18n.Texts;
import codebench.notes.MarkdownFormat;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Barra de formato de la Edición: una fila de botones encima del editor, con los colores de {@link NotesPalette}. Si no
 * caben en el ancho, se desplaza en horizontal con su barra.
 */
final class FormatBar extends JScrollPane {

    /** Pide aplicar una acción sobre la selección o el cursor de la nota activa. */
    interface Listener {
        void apply(MarkdownFormat.Action action);
    }

    private static final MarkdownFormat.Action[] ACTIONS = {
            MarkdownFormat.Action.HEADING, MarkdownFormat.Action.BOLD, MarkdownFormat.Action.ITALIC,
            MarkdownFormat.Action.STRIKE, MarkdownFormat.Action.INLINE_CODE, MarkdownFormat.Action.LIST,
            MarkdownFormat.Action.TASK, MarkdownFormat.Action.LINK, MarkdownFormat.Action.QUOTE,
            MarkdownFormat.Action.TABLE, MarkdownFormat.Action.CODE_BLOCK};

    private final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 3));
    private final List<FormatButton> buttons = new ArrayList<>();

    FormatBar(Listener listener) {
        setViewportView(row);
        setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        // Oculta al inicio, como la franja de pestañas: si la barra apareciera en la primera medida, la barra saltaría.
        getHorizontalScrollBar().setVisible(false);
        getHorizontalScrollBar().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                revalidate();
            }

            @Override
            public void componentHidden(ComponentEvent e) {
                revalidate();
            }
        });
        for (MarkdownFormat.Action action : ACTIONS) {
            FormatButton button = new FormatButton(action, tooltip(action));
            button.addActionListener(e -> listener.apply(action));
            buttons.add(button);
            row.add(button);
        }
    }

    /** Colores de la paleta: fondo, borde y botones. */
    void setPalette(NotesPalette palette) {
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, palette.rule()));
        getViewport().setBackground(palette.bg());
        row.setBackground(palette.bg());
        for (FormatButton button : buttons) {
            button.setPalette(palette);
        }
    }

    /** Sin texto editable (una nota que no se pudo leer), los botones no hacen nada. */
    void setEditable(boolean editable) {
        for (FormatButton button : buttons) {
            button.setEnabled(editable);
        }
    }

    /** Alto de la barra: la fila de botones y, solo si aparece, la barra horizontal. */
    private int barHeight() {
        JScrollBar bar = getHorizontalScrollBar();
        int scroll = bar.isVisible() ? bar.getPreferredSize().height : 0;
        return row.getPreferredSize().height + scroll + getInsets().top + getInsets().bottom;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(0, barHeight());
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(0, barHeight());
    }

    private static String tooltip(MarkdownFormat.Action action) {
        switch (action) {
            case HEADING:
                return Texts.get("onlicode.fmtHeading");
            case BOLD:
                return Texts.get("onlicode.fmtBold");
            case ITALIC:
                return Texts.get("onlicode.fmtItalic");
            case STRIKE:
                return Texts.get("onlicode.fmtStrike");
            case INLINE_CODE:
                return Texts.get("onlicode.fmtInlineCode");
            case LIST:
                return Texts.get("onlicode.fmtList");
            case TASK:
                return Texts.get("onlicode.fmtTask");
            case LINK:
                return Texts.get("onlicode.fmtLink");
            case QUOTE:
                return Texts.get("onlicode.fmtQuote");
            case TABLE:
                return Texts.get("onlicode.fmtTable");
            case CODE_BLOCK:
                return Texts.get("onlicode.fmtCodeBlock");
            default:
                throw new IllegalArgumentException("Acción sin botón: " + action);
        }
    }

    /**
     * Botón de la barra con su icono dibujado. Espacio y Enter lo activan; el anillo de foco solo aparece con el teclado.
     */
    private static final class FormatButton extends JButton {

        private static final int WIDTH = 26;
        private static final int HEIGHT = 24;
        private static final int ARC = 4;
        private static final int ICON = 16;

        private final MarkdownFormat.Action action;
        private final Fade hover = new Fade(this, Fade.QUICK_MS);
        private final FocusRing focusRing;
        private NotesPalette palette = NotesPalette.DARK;

        FormatButton(MarkdownFormat.Action action, String tooltip) {
            this.action = action;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setPreferredSize(new Dimension(WIDTH, HEIGHT));
            setToolTipText(tooltip);
            getAccessibleContext().setAccessibleName(tooltip);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            focusRing = FocusRing.install(this);
            getModel().addChangeListener(e -> {
                hover.to(getModel().isRollover() && isEnabled());
                repaint();
            });
            Dialogs.onKey(this, JComponent.WHEN_FOCUSED, "ENTER", this::doClick);
        }

        void setPalette(NotesPalette next) {
            palette = next;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                g2.setColor(Fade.mix(palette.bg(), palette.codeBg(), hover.value()));
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, ARC, ARC));
                Color ink = isEnabled()
                        ? (getModel().isRollover() ? palette.text() : palette.muted())
                        : new Color(palette.muted().getRed(), palette.muted().getGreen(), palette.muted().getBlue(), 90);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                paintIcon(g2, action, (w - ICON) / 2, (h - ICON) / 2);
                focusRing.paint(g2, ARC);
            } finally {
                g2.dispose();
            }
        }

        /** Dibuja el icono de 16×16 en (x, y), con el color actual. Las letras son texto corto; el resto son trazos. */
        private static void paintIcon(Graphics2D g, MarkdownFormat.Action action, int x, int y) {
            switch (action) {
                case HEADING:
                    letter(g, "H", Theme.UI_SMALL.deriveFont(Font.BOLD, 13f), x, y, false);
                    break;
                case BOLD:
                    letter(g, "B", Theme.UI_SMALL.deriveFont(Font.BOLD, 13f), x, y, false);
                    break;
                case ITALIC:
                    letter(g, "I", Theme.UI_SMALL.deriveFont(Font.ITALIC, 13f), x, y, false);
                    break;
                case STRIKE:
                    letter(g, "S", Theme.UI_SMALL.deriveFont(Font.PLAIN, 13f), x, y, true);
                    break;
                case INLINE_CODE:
                    chevrons(g, x, y, 4);
                    break;
                case CODE_BLOCK:
                    g.draw(new RoundRectangle2D.Float(x + 1, y + 2, 14, 12, 3, 3));
                    chevrons(g, x, y, 4);
                    break;
                case LIST:
                    for (int i = 0; i < 3; i++) {
                        int dy = y + 4 + i * 4;
                        g.fill(new Ellipse2D.Float(x + 2, dy - 1, 2.5f, 2.5f));
                        g.drawLine(x + 7, dy, x + 15, dy);
                    }
                    break;
                case TASK:
                    g.draw(new RoundRectangle2D.Float(x + 1, y + 3, 7, 7, 2, 2));
                    g.drawLine(x + 3, y + 7, x + 5, y + 9);
                    g.drawLine(x + 5, y + 9, x + 8, y + 5);
                    g.drawLine(x + 10, y + 6, x + 15, y + 6);
                    g.drawLine(x + 10, y + 11, x + 15, y + 11);
                    break;
                case LINK:
                    g.draw(new RoundRectangle2D.Float(x + 1, y + 5, 8, 6, 6, 6));
                    g.draw(new RoundRectangle2D.Float(x + 7, y + 5, 8, 6, 6, 6));
                    break;
                case QUOTE:
                    g.drawLine(x + 3, y + 2, x + 3, y + 14);
                    g.drawLine(x + 7, y + 5, x + 15, y + 5);
                    g.drawLine(x + 7, y + 9, x + 15, y + 9);
                    g.drawLine(x + 7, y + 13, x + 12, y + 13);
                    break;
                case TABLE:
                    g.draw(new RoundRectangle2D.Float(x + 1, y + 3, 14, 10, 1, 1));
                    g.drawLine(x + 1, y + 7, x + 15, y + 7);
                    g.drawLine(x + 8, y + 3, x + 8, y + 13);
                    break;
                default:
                    throw new IllegalArgumentException("Acción sin icono: " + action);
            }
        }

        /** Un carácter centrado en la casilla del icono. Con {@code strike}, lo cruza una línea. */
        private static void letter(Graphics2D g, String text, Font font, int x, int y, boolean strike) {
            Font previous = g.getFont();
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics();
            int tx = x + (ICON - fm.stringWidth(text)) / 2;
            int baseline = y + (ICON + fm.getAscent() - fm.getDescent()) / 2;
            g.drawString(text, tx, baseline);
            if (strike) {
                int mid = y + ICON / 2;
                g.drawLine(tx - 1, mid, tx + fm.stringWidth(text) + 1, mid);
            }
            g.setFont(previous);
        }

        /** Dos ángulos, «&lt;» y «&gt;», con la punta a {@code inset} píxeles del borde del icono. */
        private static void chevrons(Graphics2D g, int x, int y, int inset) {
            int left = x + inset;
            int right = x + ICON - inset;
            g.drawLine(left + 2, y + 4, left - 1, y + 8);
            g.drawLine(left - 1, y + 8, left + 2, y + 12);
            g.drawLine(right - 2, y + 4, right + 1, y + 8);
            g.drawLine(right + 1, y + 8, right - 2, y + 12);
        }
    }
}
