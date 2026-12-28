package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;

/** Barra vertical de iconos de 48 px: botones arriba y, si hace falta, abajo. La usan los dos modos. */
final class SideRail extends JPanel {

    private static final int WIDTH = 48;

    private final JPanel top = group();
    private final JPanel bottom = group();

    SideRail() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);
        setPreferredSize(new Dimension(WIDTH, 0));
        setMinimumSize(new Dimension(WIDTH, 0));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.OUTLINE));
        add(top, BorderLayout.NORTH);
        add(bottom, BorderLayout.SOUTH);
    }

    void addTop(RailButton button) {
        top.add(button);
    }

    void addBottom(RailButton button) {
        bottom.add(button);
    }

    private static JPanel group() {
        JPanel panel = new JPanel(new GridLayout(0, 1, 0, 2));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 7));
        return panel;
    }
}
