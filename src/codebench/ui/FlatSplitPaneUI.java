package codebench.ui;

import javax.swing.JComponent;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.Cursor;
import java.awt.Graphics;

/**
 * Divisor de SplitPane invisible: sin puntos ni decoración, solo el cursor de resize.
 */
public final class FlatSplitPaneUI extends BasicSplitPaneUI {

    public static FlatSplitPaneUI create() {
        return new FlatSplitPaneUI();
    }

    public static javax.swing.plaf.ComponentUI createUI(JComponent c) {
        return new FlatSplitPaneUI();
    }

    @Override
    public BasicSplitPaneDivider createDefaultDivider() {
        return new BasicSplitPaneDivider(this) {
            @Override
            public void paint(Graphics g) {
                g.setColor(Theme.BACKGROUND);
                g.fillRect(0, 0, getWidth(), getHeight());
            }

            @Override
            public int getDividerSize() {
                return splitPane.getDividerSize();
            }
        };
    }
}
