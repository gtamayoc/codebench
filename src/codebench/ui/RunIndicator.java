package codebench.ui;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Locale;

/**
 * Estado de la ejecución: qué está pasando, cuánto lleva y cómo terminó.
 * Mientras trabaja solo se repinta a sí mismo; no provoca cálculos de disposición en cada avance.
 */
final class RunIndicator extends JComponent {

    private static final int FRAME_MS = 50;
    private static final int GAP = 6;
    private static final int PREFERRED_WIDTH = 230;

    private final Timer timer = new Timer(FRAME_MS, e -> repaint());
    private StateIcon state = StateIcon.IDLE;
    private String text;
    private long startNanos;

    RunIndicator(String idleText) {
        text = idleText;
        setFont(Theme.UI_SMALL);
        FontMetrics fm = getFontMetrics(Theme.UI_SMALL);
        setPreferredSize(new Dimension(PREFERRED_WIDTH, fm.getHeight() + 4));
    }

    /** Empieza a contar el tiempo. */
    void start(String message) {
        startNanos = System.nanoTime();
        set(StateIcon.WORKING, message);
        timer.start();
    }

    /** Cambia el texto sin reiniciar el tiempo. */
    void progress(String message) {
        set(state, message);
    }

    void finish(StateIcon result, String message) {
        timer.stop();
        set(result, message);
    }

    StateIcon getState() {
        return state;
    }

    String getText() {
        return text;
    }

    private void set(StateIcon newState, String message) {
        String before = text;
        state = newState;
        text = message;
        setToolTipText(message);
        getAccessibleContext().firePropertyChange(AccessibleContext.ACCESSIBLE_NAME_PROPERTY, before, message);
        repaint();
    }

    @Override
    public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override
                public String getAccessibleName() {
                    return text;
                }

                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.STATUS_BAR;
                }
            };
        }
        return accessibleContext;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000;
            String shown = text;
            if (state == StateIcon.WORKING) {
                shown += String.format(Locale.ROOT, " · %.1f s", elapsed / 1000.0);
            }
            int available = getWidth() - StateIcon.SIZE - GAP;
            while (shown.length() > 2 && fm.stringWidth(shown) > available) {
                shown = shown.substring(0, shown.length() - 2) + "…";
            }
            int x = getWidth() - fm.stringWidth(shown);
            state.paint(g2, x - GAP - StateIcon.SIZE, (getHeight() - StateIcon.SIZE) / 2,
                    (int) (-elapsed * 0.36 % 360));
            g2.setColor(state == StateIcon.IDLE ? Theme.TEXT_MUTED
                    : state == StateIcon.WORKING ? Theme.TEXT : state.color());
            g2.drawString(shown, x, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
