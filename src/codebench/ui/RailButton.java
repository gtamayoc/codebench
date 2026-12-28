package codebench.ui;

import javax.swing.JButton;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/**
 * Botón de icono de la barra lateral. Es un JButton real: admite foco, Espacio y lectores de pantalla,
 * y actúa al soltar, así que una pulsación se puede cancelar sacando el cursor.
 */
final class RailButton extends JButton {

    enum Glyph { HOME, FOLDER, SEARCH, BRANCH, GRID, GEAR, NOTE, CONSOLE }

    private static final int SIZE = 34;
    private static final int ARC = 6;

    private final Glyph glyph;
    private final Fade hover = new Fade(this, Fade.QUICK_MS);
    private final FocusRing focusRing;
    private boolean active;

    RailButton(Glyph glyph, String name) {
        this.glyph = glyph;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setPreferredSize(new Dimension(SIZE, SIZE));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(name);
        getAccessibleContext().setAccessibleName(name);
        focusRing = FocusRing.install(this);
        getModel().addChangeListener(e -> hover.to(getModel().isRollover()));
    }

    /** Texto del tooltip, que puede incluir el atajo; el nombre accesible sigue siendo solo el del panel. */
    void setHint(String hint) {
        setToolTipText(hint);
    }

    /** Marca que el panel que controla este botón está visible. */
    void setActive(boolean newActive) {
        if (active != newActive) {
            active = newActive;
            repaint();
        }
    }

    boolean isActive() {
        return active;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean pressed = getModel().isArmed() && getModel().isPressed();
            java.awt.Color base = active ? Theme.SURFACE_HIGH : Theme.BACKGROUND;
            g2.setColor(pressed ? Theme.SURFACE_PRESSED : Fade.mix(base, Theme.SURFACE_HOVER, hover.value()));
            g2.fillRoundRect(1, 1, w - 2, h - 2, ARC, ARC);
            if (active) {
                g2.setColor(Theme.ACCENT);
                g2.fillRoundRect(1, h / 2 - 7, 2, 14, 2, 2);
            }
            g2.setColor(active ? Theme.TEXT : Fade.mix(Theme.TEXT_MUTED, Theme.TEXT, hover.value()));
            g2.setStroke(new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            drawGlyph(g2, w / 2, h / 2);
            focusRing.paint(g2, ARC);
        } finally {
            g2.dispose();
        }
    }

    private void drawGlyph(Graphics2D g2, int cx, int cy) {
        switch (glyph) {
            case HOME:
                g2.drawLine(cx - 7, cy, cx, cy - 7);
                g2.drawLine(cx, cy - 7, cx + 7, cy);
                g2.drawRect(cx - 5, cy, 10, 7);
                break;
            case FOLDER:
                g2.drawLine(cx - 7, cy - 5, cx - 3, cy - 5);
                g2.drawLine(cx - 3, cy - 5, cx - 1, cy - 3);
                g2.drawRoundRect(cx - 7, cy - 3, 14, 10, 2, 2);
                break;
            case SEARCH:
                g2.draw(new Ellipse2D.Float(cx - 6, cy - 6, 10, 10));
                g2.drawLine(cx + 3, cy + 3, cx + 7, cy + 7);
                break;
            case BRANCH:
                g2.fillOval(cx - 2, cy - 8, 4, 4);
                g2.fillOval(cx - 2, cy + 4, 4, 4);
                g2.fillOval(cx + 4, cy - 2, 4, 4);
                g2.drawLine(cx, cy - 4, cx, cy + 4);
                g2.drawLine(cx, cy, cx + 4, cy);
                break;
            case GRID:
                g2.drawRoundRect(cx - 7, cy - 7, 5, 5, 1, 1);
                g2.drawRoundRect(cx + 2, cy - 7, 5, 5, 1, 1);
                g2.drawRoundRect(cx - 7, cy + 2, 5, 5, 1, 1);
                g2.drawRoundRect(cx + 2, cy + 2, 5, 5, 1, 1);
                break;
            case GEAR:
                g2.draw(new Ellipse2D.Float(cx - 3, cy - 3, 6, 6));
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    g2.drawLine(cx + (int) (5 * Math.cos(a)), cy + (int) (5 * Math.sin(a)),
                            cx + (int) (7 * Math.cos(a)), cy + (int) (7 * Math.sin(a)));
                }
                break;
            case NOTE:
                g2.drawRoundRect(cx - 6, cy - 7, 12, 14, 2, 2);
                g2.drawLine(cx - 3, cy - 3, cx + 3, cy - 3);
                g2.drawLine(cx - 3, cy, cx + 3, cy);
                g2.drawLine(cx - 3, cy + 3, cx + 1, cy + 3);
                break;
            case CONSOLE:
            default:
                g2.drawRoundRect(cx - 7, cy - 5, 14, 10, 2, 2);
                g2.drawLine(cx - 4, cy - 2, cx - 1, cy);
                g2.drawLine(cx - 1, cy, cx - 4, cy + 2);
                g2.drawLine(cx + 1, cy + 2, cx + 4, cy + 2);
                break;
        }
    }
}
