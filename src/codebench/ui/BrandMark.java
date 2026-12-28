package codebench.ui;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Logo de CodeBench: glifo "{ }" en acento sobre fondo transparente.
 */
public final class BrandMark extends JComponent {

    private static final int SIZE = 22;
    private static final Font GLYPH_FONT = new Font(Theme.MONO.getFamily(), Font.PLAIN, 13);

    public BrandMark() {
        setPreferredSize(new Dimension(SIZE, SIZE));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Theme.TEXT_MUTED);
            g2.setFont(GLYPH_FONT);
            FontMetrics fm = g2.getFontMetrics();
            String glyph = "{}";
            int x = (SIZE - fm.stringWidth(glyph)) / 2;
            int y = (SIZE - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(glyph, x, y);
        } finally {
            g2.dispose();
        }
    }
}
