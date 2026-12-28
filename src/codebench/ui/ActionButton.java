package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;

/**
 * Botón de toolbar plano estilo IDE. PRIMARY: acento sólido. GHOST: transparente con hover.
 * STOP: el botón principal mientras hay una ejecución que se puede detener.
 * Los estados (cursor encima, pulsado, deshabilitado) salen del ButtonModel de Swing.
 */
public final class ActionButton extends JButton {

    public enum Style { PRIMARY, GHOST, STOP }

    private static final int ARC = 8;
    private static final Color CLEAR = new Color(0x1F, 0x21, 0x23, 0);

    private final Fade hover = new Fade(this, Fade.QUICK_MS);
    private final FocusRing focusRing;
    private Style style;

    public ActionButton(String text, Style style) {
        super(text);
        this.style = style;
        setFont(Theme.UI_FONT);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        focusRing = FocusRing.install(this);
        getModel().addChangeListener(e -> {
            hover.to(isEnabled() && getModel().isRollover());
            updateForeground();
        });
        updateForeground();
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** Cambia el papel del botón (por ejemplo, de Ejecutar a Detener) sin perder el foco. */
    public void setStyle(Style newStyle) {
        if (style != newStyle) {
            style = newStyle;
            updateForeground();
            repaint();
        }
    }

    /** Fija el ancho al del texto más largo que va a mostrar, para que la barra no se mueva al cambiarlo. */
    void reserveWidth(String... texts) {
        int width = 0;
        for (String text : texts) {
            width = Math.max(width, getFontMetrics(getFont()).stringWidth(text));
        }
        Insets insets = getInsets();
        setPreferredSize(new Dimension(width + insets.left + insets.right, getPreferredSize().height));
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void updateForeground() {
        Color color;
        if (!isEnabled()) {
            color = Theme.DISABLED_TEXT;
        } else if (style == Style.PRIMARY) {
            color = Theme.ON_ACCENT;
        } else if (style == Style.STOP) {
            color = Theme.ERROR_TEXT;
        } else {
            color = getModel().isRollover() || getModel().isPressed() ? Theme.TEXT : Theme.TEXT_MUTED;
        }
        if (!color.equals(getForeground())) {
            setForeground(color);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = fillColor();
            if (fill.getAlpha() > 0) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), ARC, ARC);
            }
            if (hasFocus() && style == Style.PRIMARY) {
                g2.setColor(Theme.BACKGROUND);
                g2.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, ARC, ARC);
            }
            focusRing.paint(g2, ARC);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        return new Dimension(size.width, Math.max(32, size.height));
    }

    private Color fillColor() {
        boolean pressed = getModel().isArmed() && getModel().isPressed();
        switch (style) {
            case PRIMARY:
                if (!isEnabled()) {
                    return Theme.DISABLED_FILL;
                }
                return pressed ? Theme.ACCENT_PRESSED
                        : Fade.mix(Theme.ACCENT_FILL, Theme.ACCENT_HOVER, hover.value());
            case STOP:
                if (!isEnabled()) {
                    return Theme.DISABLED_FILL;
                }
                return pressed ? Theme.SURFACE : Fade.mix(Theme.SURFACE_HIGH, Theme.SURFACE_PRESSED, hover.value());
            default:
                if (!isEnabled()) {
                    return CLEAR;
                }
                return pressed ? Theme.SURFACE_PRESSED : Fade.mix(CLEAR, Theme.SURFACE_HOVER, hover.value());
        }
    }
}
