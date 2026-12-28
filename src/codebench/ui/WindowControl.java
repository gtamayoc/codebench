package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

public final class WindowControl extends JComponent {

    public enum Kind { MINIMIZE, MAXIMIZE, CLOSE }

    private static final int BTN_WIDTH = 46;
    private static final int BTN_HEIGHT = 30;
    private static final int GLYPH_SIZE = 5;
    private static final Color CLOSE_HOVER_BG = Theme.ERROR_FILL;
    private static final Color HOVER_BG = Theme.SURFACE_HOVER;
    private static final Color PRESSED_BG = Theme.SURFACE_PRESSED;
    private static final Color GLYPH_COLOR = Theme.TEXT;
    private static final Color GLYPH_ON_CLOSE = Theme.ERROR_TEXT;

    private final Kind kind;
    private final String accessibleName;
    private boolean hovered;
    private boolean pressed;

    public WindowControl(Kind kind, Runnable action) {
        this.kind = kind;
        this.accessibleName = kind == Kind.MINIMIZE ? Texts.get("window.minimize")
                : kind == Kind.MAXIMIZE ? Texts.get("window.maximize")
                : Texts.get("window.close");
        setPreferredSize(new Dimension(BTN_WIDTH, BTN_HEIGHT));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(accessibleName);
        setFocusable(false);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovered = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered = false;
                pressed = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    pressed = true;
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && pressed) {
                    pressed = false;
                    repaint();
                    if (contains(e.getPoint())) {
                        action.run();
                    }
                }
            }
        });
    }

    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new JComponent.AccessibleJComponent() {
                @Override
                public String getAccessibleName() {
                    return accessibleName;
                }

                @Override
                public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.PUSH_BUTTON;
                }
            };
        }
        return accessibleContext;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();

            if (pressed) {
                g2.setColor(kind == Kind.CLOSE ? CLOSE_HOVER_BG.darker() : PRESSED_BG);
                g2.fillRect(0, 0, w, h);
            } else if (hovered) {
                g2.setColor(kind == Kind.CLOSE ? CLOSE_HOVER_BG : HOVER_BG);
                g2.fillRect(0, 0, w, h);
            }

            g2.setColor((hovered || pressed) && kind == Kind.CLOSE ? GLYPH_ON_CLOSE : GLYPH_COLOR);
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cx = w / 2;
            int cy = h / 2;
            drawGlyph(g2, cx, cy);
        } finally {
            g2.dispose();
        }
    }

    private void drawGlyph(Graphics2D g2, int cx, int cy) {
        switch (kind) {
            case MINIMIZE:
                g2.drawLine(cx - GLYPH_SIZE, cy, cx + GLYPH_SIZE, cy);
                break;
            case MAXIMIZE:
                g2.drawRect(cx - GLYPH_SIZE, cy - GLYPH_SIZE, GLYPH_SIZE * 2, GLYPH_SIZE * 2);
                break;
            case CLOSE:
            default:
                g2.drawLine(cx - GLYPH_SIZE, cy - GLYPH_SIZE, cx + GLYPH_SIZE, cy + GLYPH_SIZE);
                g2.drawLine(cx - GLYPH_SIZE, cy + GLYPH_SIZE, cx + GLYPH_SIZE, cy - GLYPH_SIZE);
                break;
        }
    }
}
