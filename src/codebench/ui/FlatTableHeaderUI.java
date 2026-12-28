package codebench.ui;

import javax.swing.JComponent;
import javax.swing.plaf.basic.BasicTableHeaderUI;
import javax.swing.table.JTableHeader;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Header de tabla plano: fondo sólido, solo línea inferior, sin bordes 3D de Metal.
 */
public final class FlatTableHeaderUI extends BasicTableHeaderUI {

    public static FlatTableHeaderUI create() {
        return new FlatTableHeaderUI();
    }

    public static javax.swing.plaf.ComponentUI createUI(JComponent c) {
        return new FlatTableHeaderUI();
    }

    @Override
    public void installUI(JComponent c) {
        super.installUI(c);
        JTableHeader h = (JTableHeader) c;
        h.setDefaultRenderer(new FlatHeaderRenderer());
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        super.paint(g, c);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Theme.OUTLINE);
            g2.drawLine(0, c.getHeight() - 1, c.getWidth(), c.getHeight() - 1);
        } finally {
            g2.dispose();
        }
    }
}
