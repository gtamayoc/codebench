package codebench.ui;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * Scrollbar delgado y plano: sin flechas, thumb redondeado, track transparente.
 * Se registra globalmente en {@link Theme#install()}.
 */
public final class FlatScrollBarUI extends BasicScrollBarUI {

    private static final int THUMB_WIDTH = 8;
    private static final int THUMB_ARC = 8;
    private static final int THUMB_MIN = 32;
    private static final Color THUMB_COLOR = Theme.SURFACE_PRESSED;
    private static final Color THUMB_HOVER = Theme.CONTROL_BORDER;
    private static final Color TRACK_COLOR = new Color(0, 0, 0, 0);

    private boolean thumbHovered;

    public static FlatScrollBarUI create() {
        return new FlatScrollBarUI();
    }

    public static javax.swing.plaf.ComponentUI createUI(JComponent c) {
        return new FlatScrollBarUI();
    }

    @Override
    public void installUI(JComponent c) {
        super.installUI(c);
        c.setOpaque(false);
        c.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                updateHover(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                updateHover(e);
            }
        });
        c.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (thumbHovered) {
                    thumbHovered = false;
                    c.repaint();
                }
            }
        });
    }

    private void updateHover(MouseEvent e) {
        boolean inside = getThumbBounds().contains(e.getPoint());
        if (inside != thumbHovered) {
            thumbHovered = inside;
            scrollbar.repaint();
        }
    }

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return invisible();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return invisible();
    }

    private static JButton invisible() {
        JButton b = new JButton();
        b.setPreferredSize(new Dimension(0, 0));
        b.setMaximumSize(new Dimension(0, 0));
        b.setMinimumSize(new Dimension(0, 0));
        return b;
    }

    @Override
    protected Dimension getMinimumThumbSize() {
        return scrollbar.getOrientation() == JScrollBar.VERTICAL
                ? new Dimension(THUMB_WIDTH, THUMB_MIN)
                : new Dimension(THUMB_MIN, THUMB_WIDTH);
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
        // Track transparente — no se pinta nada.
    }

    @Override
    protected void paintThumb(Graphics g, JComponent c, Rectangle thumbBounds) {
        if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(thumbHovered || isDragging ? THUMB_HOVER : THUMB_COLOR);
            if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
                int x = thumbBounds.x + thumbBounds.width - THUMB_WIDTH - 2;
                g2.fill(new RoundRectangle2D.Float(x, thumbBounds.y + 2,
                        THUMB_WIDTH, thumbBounds.height - 4, THUMB_ARC, THUMB_ARC));
            } else {
                int y = thumbBounds.y + thumbBounds.height - THUMB_WIDTH - 2;
                g2.fill(new RoundRectangle2D.Float(thumbBounds.x + 2, y,
                        thumbBounds.width - 4, THUMB_WIDTH, THUMB_ARC, THUMB_ARC));
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    protected void paintDecreaseHighlight(Graphics g) {
        // Sin highlight.
    }

    @Override
    protected void paintIncreaseHighlight(Graphics g) {
        // Sin highlight.
    }
}
