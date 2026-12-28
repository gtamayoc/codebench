package codebench.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/** Iconos del explorador, dibujados: los símbolos Unicode que se usaban no existen en todas las fuentes. */
final class FileIcons {

    static final Icon FOLDER = new FolderIcon();
    private static final Icon JAVA = new PageIcon(new Color(0xC0AC90));
    private static final Icon PYTHON = new PageIcon(new Color(0x9FB2CA));
    private static final Icon TEXT = new PageIcon(Theme.TEXT_MUTED);
    private static final Icon OTHER = new PageIcon(Theme.DISABLED_TEXT);

    private FileIcons() {
    }

    static Icon forFile(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".java")) {
            return JAVA;
        }
        if (lower.endsWith(".py")) {
            return PYTHON;
        }
        return lower.endsWith(".md") || lower.endsWith(".txt") ? TEXT : OTHER;
    }

    private abstract static class LineIcon implements Icon {

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.translate(x, y);
                draw(g2);
            } finally {
                g2.dispose();
            }
        }

        abstract void draw(Graphics2D g2);

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private static final class FolderIcon extends LineIcon {
        @Override
        void draw(Graphics2D g2) {
            g2.setColor(Theme.TEXT_MUTED);
            g2.drawLine(2, 4, 6, 4);
            g2.drawLine(6, 4, 8, 6);
            g2.drawRoundRect(2, 6, 12, 7, 2, 2);
        }
    }

    private static final class PageIcon extends LineIcon {

        private final Color color;

        PageIcon(Color color) {
            this.color = color;
        }

        @Override
        void draw(Graphics2D g2) {
            g2.setColor(color);
            Path2D page = new Path2D.Float();
            page.moveTo(4, 2);
            page.lineTo(9, 2);
            page.lineTo(12, 5);
            page.lineTo(12, 14);
            page.lineTo(4, 14);
            page.closePath();
            g2.draw(page);
            g2.drawLine(6, 8, 10, 8);
            g2.drawLine(6, 11, 10, 11);
        }
    }

    /** Flecha para plegar y desplegar carpetas. */
    static final class Chevron extends LineIcon {

        private final boolean expanded;

        Chevron(boolean expanded) {
            this.expanded = expanded;
        }

        @Override
        void draw(Graphics2D g2) {
            g2.setColor(Theme.TEXT_MUTED);
            if (expanded) {
                g2.drawLine(5, 7, 8, 10);
                g2.drawLine(8, 10, 11, 7);
            } else {
                g2.drawLine(7, 5, 10, 8);
                g2.drawLine(10, 8, 7, 11);
            }
        }
    }
}
