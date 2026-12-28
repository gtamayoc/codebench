package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Function;

/**
 * Lista para elegir un elemento con título y detalle (sesiones, proyectos, versiones).
 * Se abre con doble clic o Enter, resalta la fila bajo el cursor y explica qué hacer si está vacía.
 */
final class ChoiceList<T> extends JList<T> {

    private final String emptyText;
    private int hoveredRow = -1;

    ChoiceList(DefaultListModel<T> model, String emptyText, Function<T, String> title, Function<T, String> detail,
               Runnable open) {
        super(model);
        this.emptyText = emptyText;
        setBackground(Theme.SURFACE);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFixedCellHeight(48);
        setCellRenderer(new TwoLineRenderer(title, detail));
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                setHoveredRow(rowAt(e));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                setHoveredRow(-1);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && rowAt(e) >= 0) {
                    open.run();
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        Dialogs.onKey(this, JComponent.WHEN_FOCUSED, "ENTER", open);
    }

    /** Fila que contiene el punto, o -1 si está en la zona vacía bajo la última fila. */
    private int rowAt(MouseEvent e) {
        int index = locationToIndex(e.getPoint());
        Rectangle cell = index < 0 ? null : getCellBounds(index, index);
        return cell != null && cell.contains(e.getPoint()) ? index : -1;
    }

    private void setHoveredRow(int row) {
        if (row == hoveredRow) {
            return;
        }
        int before = hoveredRow;
        hoveredRow = row;
        repaintRow(before);
        repaintRow(row);
    }

    private void repaintRow(int row) {
        Rectangle cell = row < 0 ? null : getCellBounds(row, row);
        if (cell != null) {
            repaint(cell);
        }
    }

    /** La lista ocupa todo el hueco aunque tenga pocas filas: así el texto de lista vacía queda centrado. */
    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (getModel().getSize() > 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(Theme.UI_SMALL);
            g2.setColor(Theme.TEXT_MUTED);
            FontMetrics fm = g2.getFontMetrics();
            String[] lines = emptyText.split("\n");
            int lineHeight = fm.getHeight() + 2;
            int y = (getHeight() - lines.length * lineHeight) / 2 + fm.getAscent();
            for (String line : lines) {
                g2.drawString(line, Math.max(8, (getWidth() - fm.stringWidth(line)) / 2), y);
                y += lineHeight;
            }
        } finally {
            g2.dispose();
        }
    }

    /** Un único panel reutilizado para todas las filas: sin interpretar HTML en cada pintado. */
    private final class TwoLineRenderer extends JPanel implements ListCellRenderer<T> {

        private final JLabel title = new JLabel();
        private final JLabel detail = new JLabel();
        private final Function<T, String> titleOf;
        private final Function<T, String> detailOf;

        TwoLineRenderer(Function<T, String> titleOf, Function<T, String> detailOf) {
            super(new GridLayout(2, 1));
            this.titleOf = titleOf;
            this.detailOf = detailOf;
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            title.setFont(Theme.UI_FONT.deriveFont(Font.BOLD));
            detail.setFont(Theme.UI_SMALL);
            // Un nombre que empiece por "<html>" se muestra tal cual, no se interpreta.
            title.putClientProperty("html.disable", Boolean.TRUE);
            detail.putClientProperty("html.disable", Boolean.TRUE);
            add(title);
            add(detail);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends T> list, T value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            title.setText(titleOf.apply(value));
            detail.setText(detailOf.apply(value));
            title.setForeground(Theme.TEXT);
            detail.setForeground(isSelected ? Theme.TEXT : Theme.TEXT_MUTED);
            setBackground(isSelected ? Theme.SELECTION : index == hoveredRow ? Theme.SURFACE_HOVER : Theme.SURFACE);
            return this;
        }
    }
}
