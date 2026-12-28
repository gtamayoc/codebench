package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.geom.RoundRectangle2D;

/**
 * Barra de Buscar y reemplazar de la Edición, encima del editor. La primera fila busca; con Ctrl+H aparece también la
 * fila de Reemplazar. Colores de {@link NotesPalette}. Solo muestra y reenvía acciones: la lógica está en el panel de
 * Notas.
 */
final class FindBar extends JPanel {

    /** Acciones de la barra, que el panel de Notas resuelve sobre la nota activa. */
    interface Listener {
        /** El texto de «Buscar» cambió. */
        void queryChanged();

        void next();

        void previous();

        void replaceOne();

        void replaceAll();

        void close();
    }

    private final JLabel findLabel = new JLabel(Texts.get("onlicode.findLabel"));
    private final JLabel replaceLabel = new JLabel(Texts.get("onlicode.replaceLabel"));
    private final JLabel count = new JLabel();
    private final JTextField query = new JTextField(18);
    private final JTextField replacement = new JTextField(18);
    private final JPanel replaceRow = row();
    private final TextButton previousButton = new TextButton(Texts.get("onlicode.findPrevious"));
    private final TextButton nextButton = new TextButton(Texts.get("onlicode.findNext"));
    private final TextButton closeButton = new TextButton(Texts.get("onlicode.findClose"));
    private final TextButton replaceOneButton = new TextButton(Texts.get("onlicode.replaceOne"));
    private final TextButton replaceAllButton = new TextButton(Texts.get("onlicode.replaceAll"));
    private final JLabel[] labels = {findLabel, replaceLabel, count};
    private final JTextField[] fields = {query, replacement};
    private final TextButton[] buttons = {previousButton, nextButton, closeButton, replaceOneButton, replaceAllButton};
    private NotesPalette palette = NotesPalette.DARK;

    FindBar(Listener listener) {
        super(new BorderLayout());

        JPanel findRow = new JPanel(new BorderLayout());
        findRow.setOpaque(false);
        findRow.add(row(findLabel, query, count, previousButton, nextButton), BorderLayout.WEST);
        findRow.add(row(closeButton), BorderLayout.EAST);

        replaceRow.add(replaceLabel);
        replaceRow.add(replacement);
        replaceRow.add(replaceOneButton);
        replaceRow.add(replaceAllButton);
        replaceRow.setVisible(false);

        add(findRow, BorderLayout.NORTH);
        add(replaceRow, BorderLayout.SOUTH);

        query.getAccessibleContext().setAccessibleName(Texts.get("onlicode.findLabel"));
        replacement.getAccessibleContext().setAccessibleName(Texts.get("onlicode.replaceLabel"));
        for (JTextField field : fields) {
            field.setFont(Theme.UI_SMALL);
            field.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            field.addFocusListener(new FocusListener() {
                @Override
                public void focusGained(FocusEvent e) {
                    field.setBorder(border(palette.caret()));
                }

                @Override
                public void focusLost(FocusEvent e) {
                    field.setBorder(border(palette.rule()));
                }
            });
        }
        for (JLabel label : labels) {
            label.setFont(Theme.UI_SMALL);
        }
        count.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));

        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                listener.queryChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                listener.queryChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                // Los cambios de atributos no alteran el texto buscado.
            }
        });
        Dialogs.onKey(query, JComponent.WHEN_FOCUSED, "ENTER", listener::next);
        Dialogs.onKey(query, JComponent.WHEN_FOCUSED, "shift ENTER", listener::previous);
        Dialogs.onKey(replacement, JComponent.WHEN_FOCUSED, "ENTER", listener::replaceOne);
        previousButton.addActionListener(e -> listener.previous());
        nextButton.addActionListener(e -> listener.next());
        closeButton.addActionListener(e -> listener.close());
        replaceOneButton.addActionListener(e -> listener.replaceOne());
        replaceAllButton.addActionListener(e -> listener.replaceAll());

        setPalette(NotesPalette.DARK);
    }

    /** Muestra la fila de Reemplazar (Ctrl+H) o la oculta (Ctrl+F). El llamador revalida el diseño. */
    void showReplace(boolean on) {
        replaceRow.setVisible(on);
    }

    String query() {
        return query.getText();
    }

    String replacement() {
        return replacement.getText();
    }

    /** El contador «N de M» o «0 resultados». Vacío sin consulta. */
    void setCount(String text) {
        count.setText(text);
    }

    /** Lleva el foco a «Buscar» y selecciona su texto, para escribir encima. */
    void focusQuery() {
        query.requestFocusInWindow();
        query.selectAll();
    }

    void setPalette(NotesPalette next) {
        palette = next;
        setBackground(next.bg());
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, next.rule()));
        for (JLabel label : labels) {
            label.setForeground(next.muted());
        }
        for (JTextField field : fields) {
            field.setBackground(next.codeBg());
            field.setForeground(next.text());
            field.setCaretColor(next.caret());
            field.setSelectionColor(next.selection());
            field.setSelectedTextColor(next.text());
            field.setBorder(border(next.rule()));
        }
        for (TextButton button : buttons) {
            button.setPalette(next);
        }
        repaint();
    }

    private static JPanel row(JComponent... items) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        panel.setOpaque(false);
        for (JComponent item : items) {
            panel.add(item);
        }
        return panel;
    }

    /** Borde de 1 px del color indicado, con el mismo relleno que el texto del campo. */
    private static Border border(Color color) {
        return BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(color),
                BorderFactory.createEmptyBorder(1, 5, 1, 5));
    }

    /** Botón de texto con los colores de la paleta: fondo al pasar el ratón, anillo de foco con el teclado. */
    private static final class TextButton extends JButton {

        private static final int ARC = 6;

        private final Fade hover = new Fade(this, Fade.QUICK_MS);
        private final FocusRing focusRing;
        private NotesPalette palette = NotesPalette.DARK;

        TextButton(String text) {
            super(text);
            setFont(Theme.UI_SMALL);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
            setToolTipText(text);
            getAccessibleContext().setAccessibleName(text);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            focusRing = FocusRing.install(this);
            getModel().addChangeListener(e -> {
                hover.to(getModel().isRollover());
                repaint();
            });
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
                g2.setColor(Fade.mix(palette.bg(), palette.codeBg(), hover.value()));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ARC, ARC));
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                String label = getText();
                int x = (getWidth() - fm.stringWidth(label)) / 2;
                int baseline = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                g2.setColor(isEnabled() ? palette.text() : palette.muted());
                g2.drawString(label, x, baseline);
                focusRing.paint(g2, ARC);
            } finally {
                g2.dispose();
            }
        }
    }
}
