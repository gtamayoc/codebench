package codebench.ui;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Color;

/**
 * Transición breve entre dos estados de un componente (por ejemplo, reposo y cursor encima).
 * Solo repinta su componente y el temporizador se detiene al llegar al final: en reposo no consume nada.
 * Es reversible: si el estado cambia a mitad de camino, continúa desde el valor actual.
 */
final class Fade {

    static final int QUICK_MS = 90;
    private static final int FRAME_MS = 15;

    private final JComponent target;
    private final int durationMs;
    private final Timer timer;
    private boolean on;
    private float value;
    private long lastNanos;

    Fade(JComponent target, int durationMs) {
        this.target = target;
        this.durationMs = durationMs;
        this.timer = new Timer(FRAME_MS, e -> step());
    }

    void to(boolean newState) {
        if (on == newState) {
            return;
        }
        on = newState;
        if (!target.isShowing()) {
            timer.stop();
            value = on ? 1f : 0f;
            return;
        }
        lastNanos = System.nanoTime();
        timer.start();
    }

    float value() {
        return value;
    }

    private void step() {
        long now = System.nanoTime();
        float delta = (now - lastNanos) / 1_000_000f / durationMs;
        lastNanos = now;
        value = Math.max(0f, Math.min(1f, on ? value + delta : value - delta));
        if (value == (on ? 1f : 0f)) {
            timer.stop();
        }
        target.repaint();
    }

    /** Mezcla dos colores, incluida la transparencia. */
    static Color mix(Color from, Color to, float t) {
        if (t <= 0f) {
            return from;
        }
        if (t >= 1f) {
            return to;
        }
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t),
                Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * t));
    }
}
