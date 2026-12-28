package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * ComboBox plano: fondo oscuro, flecha chevron simple, popup sin bordes 3D.
 */
public final class FlatComboBoxUI extends BasicComboBoxUI {

    private static final int ARC = 4;
    private static final Color ARROW_COLOR = Theme.TEXT_MUTED;

    private Fade hover;
    private final MouseAdapter hoverTracker = new MouseAdapter() {
        @Override
        public void mouseEntered(MouseEvent e) {
            hover.to(comboBox.isEnabled());
        }

        @Override
        public void mouseExited(MouseEvent e) {
            hover.to(false);
        }
    };

    public static FlatComboBoxUI create() {
        return new FlatComboBoxUI();
    }

    public static javax.swing.plaf.ComponentUI createUI(JComponent c) {
        return new FlatComboBoxUI();
    }

    @Override
    public void installUI(JComponent c) {
        super.installUI(c);
        comboBox.setOpaque(false);
        comboBox.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 6));
        comboBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        hover = new Fade(comboBox, Fade.QUICK_MS);
        comboBox.addMouseListener(hoverTracker);
        arrowButton.addMouseListener(hoverTracker);
    }

    @Override
    public void uninstallUI(JComponent c) {
        c.removeMouseListener(hoverTracker);
        super.uninstallUI(c);
    }

    /** El foco lo indica el borde, no un recuadro sobre el texto. */
    @Override
    public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
        super.paintCurrentValue(g, bounds, false);
    }

    @Override
    protected JButton createArrowButton() {
        JButton arrow = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(comboBox.isEnabled() ? ARROW_COLOR : Theme.DISABLED_TEXT);
                    g2.setStroke(new java.awt.BasicStroke(1.5f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                    int cx = getWidth() / 2;
                    int cy = getHeight() / 2;
                    Path2D chevron = new Path2D.Float();
                    chevron.moveTo(cx - 4, cy - 2);
                    chevron.lineTo(cx, cy + 2);
                    chevron.lineTo(cx + 4, cy - 2);
                    g2.draw(chevron);
                } finally {
                    g2.dispose();
                }
            }
        };
        arrow.setPreferredSize(new Dimension(24, 24));
        arrow.setContentAreaFilled(false);
        arrow.setBorderPainted(false);
        arrow.setFocusPainted(false);
        arrow.setOpaque(false);
        return arrow;
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Fade.mix(comboBox.getBackground(), Theme.SURFACE_HOVER, hover.value()));
            g2.fill(new RoundRectangle2D.Float(0, 0, c.getWidth(), c.getHeight(), ARC, ARC));
            g2.setColor(comboBox.isEnabled() && comboBox.hasFocus() ? Theme.ACCENT : Theme.CONTROL_BORDER);
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, c.getWidth() - 1f, c.getHeight() - 1f, ARC, ARC));
        } finally {
            g2.dispose();
        }
        super.paint(g, c);
    }

    @Override
    protected ComboPopup createPopup() {
        BasicComboPopup popup = new BasicComboPopup(comboBox) {
            @Override
            protected JScrollPane createScroller() {
                JScrollPane scroller = super.createScroller();
                scroller.setBorder(BorderFactory.createEmptyBorder());
                scroller.getVerticalScrollBar().setUI(FlatScrollBarUI.create());
                return scroller;
            }
        };
        popup.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.OUTLINE),
                BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        popup.getList().setBackground(Theme.SURFACE);
        popup.getList().setForeground(Theme.TEXT);
        popup.getList().setSelectionBackground(Theme.SELECTION);
        popup.getList().setSelectionForeground(Theme.TEXT);
        popup.getList().setFont(Theme.UI_FONT);
        popup.getList().setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                                                           int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
                setBackground(isSelected ? Theme.SELECTION : Theme.SURFACE);
                setForeground(Theme.TEXT);
                return this;
            }
        });
        return popup;
    }
}
