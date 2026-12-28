package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

/**
 * Aviso breve en la esquina inferior derecha. No roba el foco ni bloquea: desaparece solo, salvo que
 * el cursor esté encima. Puede ofrecer una acción (por ejemplo, Deshacer). Solo hay uno por ventana.
 */
final class Toast extends JPanel {

    private static final String KEY = "codebench.toast";
    private static final int MARGIN = 16;
    private static final int BOTTOM = 60;
    private static final int MAX_WIDTH = 440;
    private static final int SHOW_MS = 3_500;
    private static final int SHOW_WITH_ACTION_MS = 7_000;
    private static final int FADE_MS = 120;
    private static final int ARC = 6;

    private final JRootPane root;
    private final Fade fade = new Fade(this, FADE_MS);
    private final Timer hideTimer;
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent e) {
            place();
        }
    };

    static void show(RootPaneContainer window, StateIcon icon, String text) {
        show(window, icon, text, null, null);
    }

    static void show(RootPaneContainer window, StateIcon icon, String text, String actionText, Runnable action) {
        JRootPane root = window.getRootPane();
        Object previous = root.getClientProperty(KEY);
        if (previous instanceof Toast) {
            ((Toast) previous).close();
        }
        Toast toast = new Toast(root, icon, text, actionText, action);
        root.putClientProperty(KEY, toast);
        root.getLayeredPane().add(toast, JLayeredPane.POPUP_LAYER);
        root.getLayeredPane().addComponentListener(toast.follow);
        toast.place();
        toast.fade.to(true);
        toast.hideTimer.start();
    }

    private Toast(JRootPane root, StateIcon icon, String text, String actionText, Runnable action) {
        super(new BorderLayout(8, 0));
        this.root = root;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, actionText == null ? 14 : 6));

        JLabel message = new JLabel(text, icon, JLabel.LEFT);
        message.setIconTextGap(8);
        message.setFont(Theme.UI_SMALL);
        message.setForeground(Theme.TEXT);
        add(message, BorderLayout.CENTER);
        if (actionText != null) {
            ActionButton button = new ActionButton(actionText, ActionButton.Style.GHOST);
            button.addActionListener(e -> {
                close();
                action.run();
            });
            add(button, BorderLayout.EAST);
        }
        hideTimer = new Timer(actionText == null ? SHOW_MS : SHOW_WITH_ACTION_MS, e -> tryHide());
        hideTimer.setRepeats(false);
    }

    private void tryHide() {
        if (getMousePosition(true) != null) {
            hideTimer.setInitialDelay(800);
            hideTimer.restart();
            return;
        }
        fade.to(false);
        Timer remove = new Timer(FADE_MS + 30, e -> close());
        remove.setRepeats(false);
        remove.start();
    }

    private void close() {
        hideTimer.stop();
        JLayeredPane layer = root.getLayeredPane();
        layer.removeComponentListener(follow);
        if (getParent() != null) {
            layer.remove(this);
            layer.repaint(getX(), getY(), getWidth(), getHeight());
        }
        if (root.getClientProperty(KEY) == this) {
            root.putClientProperty(KEY, null);
        }
    }

    private void place() {
        Dimension size = getPreferredSize();
        JLayeredPane layer = root.getLayeredPane();
        int width = Math.min(Math.min(size.width, MAX_WIDTH), layer.getWidth() - 2 * MARGIN);
        setBounds(layer.getWidth() - width - MARGIN, layer.getHeight() - size.height - BOTTOM, width, size.height);
        validate();
    }

    @Override
    public void paint(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setComposite(AlphaComposite.SrcOver.derive(fade.value()));
            super.paint(g2);
        } finally {
            g2.dispose();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.SURFACE_HIGH);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
            g2.setColor(Theme.SURFACE_PRESSED);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
        } finally {
            g2.dispose();
        }
    }
}
