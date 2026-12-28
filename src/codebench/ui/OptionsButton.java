package codebench.ui;

import javax.swing.JButton;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;

/**
 * Botón «⋯» de la cabecera de Notas. Es un JButton real: Espacio y Enter lo activan, y el anillo de foco
 * solo aparece con el teclado. Los tres puntos se pintan con {@code Graphics2D}, no con un carácter.
 */
final class OptionsButton extends JButton {

    private static final int WIDTH = 26;
    private static final int HEIGHT = 24;
    private static final int ARC = 4;
    private static final double DOT = 2.5;
    private static final int DOT_STEP = 4;

    private final Fade hover = new Fade(this, Fade.QUICK_MS);
    private final FocusRing focusRing;
    private boolean open;

    OptionsButton(String name) {
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(name);
        getAccessibleContext().setAccessibleName(name);
        focusRing = FocusRing.install(this);
        getModel().addChangeListener(e -> syncHover());
    }

    /** Mientras el menú está abierto, el botón conserva el aspecto de cursor encima. */
    void setOpen(boolean newOpen) {
        if (open != newOpen) {
            open = newOpen;
            syncHover();
        }
    }

    private void syncHover() {
        hover.to(getModel().isRollover() || open);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean pressed = getModel().isArmed() && getModel().isPressed();
            g2.setColor(pressed ? Theme.SURFACE_PRESSED
                    : Fade.mix(Theme.BACKGROUND, Theme.SURFACE_HOVER, hover.value()));
            g2.fillRoundRect(0, 0, w, h, ARC, ARC);
            g2.setColor(pressed ? Theme.TEXT : Fade.mix(Theme.TEXT_MUTED, Theme.TEXT, hover.value()));
            double cx = w / 2.0;
            double cy = h / 2.0;
            for (int i = -1; i <= 1; i++) {
                g2.fill(new Ellipse2D.Double(cx + i * DOT_STEP - DOT / 2, cy - DOT / 2, DOT, DOT));
            }
            focusRing.paint(g2, ARC);
        } finally {
            g2.dispose();
        }
    }
}
