package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.border.Border;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;

/**
 * Foco visible. En los botones el anillo aparece al llegar con el teclado y no al pulsar con el ratón;
 * en los campos de texto se resalta el borde siempre que se puede escribir en ellos.
 */
final class FocusRing implements FocusListener {

    private final JComponent target;
    private boolean visible;

    private FocusRing(JComponent target) {
        this.target = target;
    }

    static FocusRing install(JComponent target) {
        FocusRing ring = new FocusRing(target);
        target.addFocusListener(ring);
        return ring;
    }

    void paint(Graphics2D g2, int arc) {
        if (visible) {
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(1, 1, target.getWidth() - 3, target.getHeight() - 3, arc, arc);
        }
    }

    @Override
    public void focusGained(FocusEvent e) {
        visible = e.getCause() != FocusEvent.Cause.MOUSE_EVENT;
        target.repaint();
    }

    @Override
    public void focusLost(FocusEvent e) {
        visible = false;
        target.repaint();
    }

    /** Borde de 1 px que pasa al color de acento mientras el campo tiene el foco. */
    static void onField(JComponent field, int top, int left, int bottom, int right) {
        Border padding = BorderFactory.createEmptyBorder(top, left, bottom, right);
        Border idle = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.CONTROL_BORDER), padding);
        Border focused = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.ACCENT, 2),
                BorderFactory.createEmptyBorder(top - 1, left - 1, bottom - 1, right - 1));
        field.setBorder(idle);
        field.addFocusListener(new FocusListener() {
            @Override
            public void focusGained(FocusEvent e) {
                field.setBorder(focused);
            }

            @Override
            public void focusLost(FocusEvent e) {
                field.setBorder(idle);
            }
        });
    }
}
