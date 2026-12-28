package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Panel plano de IDE: fondo sólido, sin bordes redondeados, cabecera discreta.
 */
public final class Card extends JPanel {

    private int minimumWidth;

    public Card() {
        super(new BorderLayout(0, 0));
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
    }

    public Card(String title) {
        this();
        JLabel header = new JLabel(title);
        header.setFont(Theme.UI_HEADER);
        header.setForeground(Theme.TEXT);
        header.setBorder(BorderFactory.createEmptyBorder(8, 12, 6, 12));
        header.setOpaque(true);
        header.setBackground(Theme.SURFACE);
        add(header, BorderLayout.NORTH);
    }

    public void setBody(Component body) {
        add(body, BorderLayout.CENTER);
    }

    /**
     * Ancho por debajo del cual un divisor no puede estrechar la tarjeta, aunque su contenido admita menos. El alto
     * mínimo sigue siendo el del contenido.
     */
    public void setMinimumWidth(int width) {
        this.minimumWidth = Math.max(0, width);
    }

    @Override
    public Dimension getMinimumSize() {
        Dimension natural = super.getMinimumSize();
        return minimumWidth > natural.width ? new Dimension(minimumWidth, natural.height) : natural;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Theme.SURFACE);
            g2.fillRect(0, 0, getWidth(), getHeight());
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
