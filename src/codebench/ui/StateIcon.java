package codebench.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;

/** Símbolos de estado de 12 px. La forma distingue el resultado, no solo el color. */
enum StateIcon implements Icon {

    IDLE, WORKING, OK, WARNING, ERROR;

    static final int SIZE = 12;

    Color color() {
        switch (this) {
            case OK:
                return Theme.SUCCESS;
            case WARNING:
                return Theme.WARNING;
            case ERROR:
                return Theme.ERROR_TEXT;
            case WORKING:
                return Theme.ACCENT_TEXT;
            default:
                return Theme.TEXT_MUTED;
        }
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        paint(g, x, y, 60);
    }

    /** {@code angle} solo afecta a WORKING: permite animar el arco. */
    void paint(Graphics g, int x, int y, int angle) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.translate(x, y);
            g2.setColor(color());
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case OK:
                    g2.drawLine(2, 6, 5, 9);
                    g2.drawLine(5, 9, 10, 3);
                    break;
                case ERROR:
                    g2.drawLine(3, 3, 9, 9);
                    g2.drawLine(9, 3, 3, 9);
                    break;
                case WARNING:
                    g2.drawLine(6, 2, 6, 7);
                    g2.drawLine(6, 10, 6, 10);
                    break;
                case WORKING:
                    g2.draw(new Arc2D.Float(1.5f, 1.5f, 9f, 9f, angle, 260, Arc2D.OPEN));
                    break;
                default:
                    g2.fillOval(4, 4, 5, 5);
                    break;
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return SIZE;
    }

    @Override
    public int getIconHeight() {
        return SIZE;
    }
}
