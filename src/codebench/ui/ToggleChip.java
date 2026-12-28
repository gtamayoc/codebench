package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JToggleButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Tab plano estilo IDE: texto discreto que se ilumina al seleccionar,
 * con un indicador de línea inferior de 2px en el acento.
 */
public final class ToggleChip extends JToggleButton {

    private static final int UNDERLINE_H = 2;
    private static final Color CLEAR = new Color(0x1F, 0x21, 0x23, 0);

    private final Fade hover = new Fade(this, Fade.QUICK_MS);
    private final Fade selection = new Fade(this, Fade.QUICK_MS);
    private final FocusRing focusRing;

    public ToggleChip(String text, boolean selected) {
        super(text, selected);
        setFont(Theme.UI_FONT);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(Texts.format("toggle.tooltip", text.toLowerCase()));
        focusRing = FocusRing.install(this);
        getModel().addChangeListener(e -> syncState());
        syncState();
    }

    private void syncState() {
        hover.to(getModel().isRollover());
        selection.to(isSelected());
        Color color;
        if (!isEnabled()) {
            color = Theme.DISABLED_TEXT;
        } else {
            color = isSelected() || getModel().isRollover() ? Theme.TEXT : Theme.TEXT_MUTED;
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
            boolean pressed = getModel().isArmed() && getModel().isPressed();
            g2.setColor(pressed ? Theme.SURFACE_PRESSED : Fade.mix(CLEAR, Theme.SURFACE_HOVER, hover.value()));
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (selection.value() > 0f) {
                g2.setColor(Fade.mix(CLEAR, Theme.ACCENT, selection.value()));
                g2.fillRect(0, getHeight() - UNDERLINE_H, getWidth(), UNDERLINE_H);
            }
            focusRing.paint(g2, 4);
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
