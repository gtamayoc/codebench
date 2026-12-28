package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.OnliCodeState;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

/**
 * Pantalla de inicio: elegir el modo de trabajo.
 *
 * Sigue visible mientras se elige la sesión o el proyecto y mientras se prepara la ventana del modo;
 * quien la abre la cierra cuando esa ventana ya se ve. Así nunca hay un momento sin nada en pantalla.
 */
public final class LauncherWindow extends JFrame {

    private static final int WIDTH = 620;
    private static final int HEIGHT = 344;

    public enum Mode { LEET, ONLICODE }

    private final ModeCard leetCard;
    private final ModeCard onliCard;
    private final ModeCard lastCard;

    public LauncherWindow(OnliCodeState state, Consumer<Mode> onChoose) {
        super(Texts.get("launcher.title"));
        setUndecorated(true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(WIDTH, HEIGHT);
        setLocationRelativeTo(null);
        setResizable(false);

        boolean onliLast = "onlicode".equals(state.getLastMode());
        leetCard = new ModeCard("<>", Texts.get("launcher.leet"), Texts.get("launcher.leetDesc"), !onliLast);
        onliCard = new ModeCard("{}", Texts.get("launcher.onlicode"), Texts.get("launcher.onlicodeDesc"), onliLast);
        lastCard = onliLast ? onliCard : leetCard;
        leetCard.addActionListener(e -> onChoose.accept(Mode.LEET));
        onliCard.addActionListener(e -> onChoose.accept(Mode.ONLICODE));

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(buildCards(), BorderLayout.CENTER);
        setContentPane(root);

        // Flechas para pasar de un modo a otro, Enter o Espacio para abrir y Esc para salir.
        Dialogs.onKey(leetCard, JComponent.WHEN_FOCUSED, "RIGHT", onliCard::requestFocusInWindow);
        Dialogs.onKey(onliCard, JComponent.WHEN_FOCUSED, "LEFT", leetCard::requestFocusInWindow);
        Dialogs.onKey(leetCard, JComponent.WHEN_FOCUSED, "ENTER", leetCard::doClick);
        Dialogs.onKey(onliCard, JComponent.WHEN_FOCUSED, "ENTER", onliCard::doClick);
        Dialogs.onKey(getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, "ESCAPE", this::dispose);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                lastCard.requestFocusInWindow();
            }
        });
    }

    /** Muestra en la tarjeta elegida que el modo se está abriendo y bloquea las dos para no abrirlo dos veces. */
    public void showOpening(Mode mode) {
        leetCard.setOpening(mode == Mode.LEET);
        onliCard.setOpening(mode == Mode.ONLICODE);
        leetCard.setEnabled(false);
        onliCard.setEnabled(false);
    }

    /** Vuelve a permitir la elección, por ejemplo si se cancela la lista de sesiones. */
    public void showReady() {
        ModeCard chosen = onliCard.opening ? onliCard : leetCard;
        for (ModeCard card : new ModeCard[]{leetCard, onliCard}) {
            card.setOpening(false);
            card.setEnabled(true);
        }
        chosen.requestFocusInWindow();
    }

    private JPanel buildHeader() {
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(new WindowControl(WindowControl.Kind.MINIMIZE, () -> setState(ICONIFIED)));
        controls.add(new WindowControl(WindowControl.Kind.CLOSE, this::dispose));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        brand.setOpaque(false);
        brand.add(new BrandMark());
        JLabel title = new JLabel(Texts.get("launcher.title"));
        title.setFont(Theme.BRAND_FONT);
        title.setForeground(Theme.TEXT);
        brand.add(title);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(3, 8, 3, 0)));
        header.add(brand, BorderLayout.WEST);
        header.add(controls, BorderLayout.EAST);
        Dialogs.draggable(this, header);
        return header;
    }

    private JPanel buildCards() {
        JLabel subtitle = new JLabel(Texts.get("launcher.subtitle"), SwingConstants.CENTER);
        subtitle.setFont(Theme.UI_FONT);
        subtitle.setForeground(Theme.TEXT_MUTED);
        subtitle.setBorder(BorderFactory.createEmptyBorder(24, 0, 16, 0));

        JPanel cardsRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 24, 0));
        cardsRow.setOpaque(false);
        cardsRow.add(leetCard);
        cardsRow.add(onliCard);

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.add(subtitle, BorderLayout.NORTH);
        center.add(cardsRow, BorderLayout.CENTER);
        return center;
    }

    /** Tarjeta de un modo. Es un botón: actúa al soltar, admite teclado y se puede deshabilitar. */
    private static final class ModeCard extends JButton {

        private static final int CARD_W = 248;
        private static final int CARD_H = 212;
        private static final int ARC = 10;
        private static final Font GLYPH_FONT = new Font(Theme.MONO.getFamily(), Font.PLAIN, 32);

        private final String glyph;
        private final boolean lastUsed;
        private final JLabel footer = new JLabel(" ", SwingConstants.CENTER);
        private final Fade hover = new Fade(this, Fade.QUICK_MS);
        private final FocusRing focusRing;
        private boolean opening;

        ModeCard(String glyph, String title, String description, boolean lastUsed) {
            this.glyph = glyph;
            this.lastUsed = lastUsed;
            setLayout(new BorderLayout(0, 8));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setPreferredSize(new Dimension(CARD_W, CARD_H));
            // El hueco superior lo ocupa el símbolo, que pinta la propia tarjeta.
            setBorder(BorderFactory.createEmptyBorder(84, 20, 14, 20));
            getAccessibleContext().setAccessibleName(title);
            getAccessibleContext().setAccessibleDescription(description);

            JLabel titleLabel = new JLabel(title, SwingConstants.CENTER);
            titleLabel.setFont(Theme.BRAND_FONT);
            titleLabel.setForeground(Theme.TEXT);

            // Sin ancho fijo en el HTML: el texto se ajusta al ancho real de la tarjeta.
            JLabel descLabel = new JLabel("<html><div style='text-align:center'>" + description + "</div></html>",
                    SwingConstants.CENTER);
            descLabel.setVerticalAlignment(SwingConstants.TOP);
            descLabel.setFont(Theme.UI_SMALL);
            descLabel.setForeground(Theme.TEXT_MUTED);

            footer.setFont(Theme.UI_HEADER);
            footer.setForeground(Theme.ACCENT_TEXT);
            footer.setIconTextGap(6);

            add(titleLabel, BorderLayout.NORTH);
            add(descLabel, BorderLayout.CENTER);
            add(footer, BorderLayout.SOUTH);

            focusRing = FocusRing.install(this);
            getModel().addChangeListener(e -> hover.to(getModel().isRollover()));
            setOpening(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setOpening(boolean value) {
            opening = value;
            footer.setIcon(opening ? StateIcon.WORKING : null);
            footer.setText(opening ? Texts.get("launcher.opening") : lastUsed ? Texts.get("launcher.lastMode") : " ");
            repaint();
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean pressed = getModel().isArmed() && getModel().isPressed();
                boolean dimmed = !isEnabled() && !opening;
                Color fill = opening ? Theme.SURFACE_HIGH
                        : pressed ? Theme.BACKGROUND
                        : dimmed ? Theme.DISABLED_FILL
                        : Fade.mix(Theme.SURFACE, Theme.SURFACE_HIGH, hover.value());
                Color line = opening || pressed ? Theme.ACCENT
                        : Fade.mix(Theme.OUTLINE, Theme.ACCENT, dimmed ? 0f : hover.value());
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.setColor(line);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                focusRing.paint(g2, ARC);

                g2.setColor(dimmed ? Theme.DISABLED_TEXT : Theme.ACCENT);
                g2.setFont(GLYPH_FONT);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(glyph, (getWidth() - fm.stringWidth(glyph)) / 2, 34 + fm.getAscent() / 2 + 14);
            } finally {
                g2.dispose();
            }
        }
    }
}
