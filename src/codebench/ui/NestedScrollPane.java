package codebench.ui;

import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.event.MouseWheelEvent;

/** Pasa la rueda vertical al panel exterior cuando el contenido interior ya no puede avanzar. */
final class NestedScrollPane extends JScrollPane {

    NestedScrollPane(Component view) {
        super(view);
    }

    @Override
    protected void processMouseWheelEvent(MouseWheelEvent event) {
        JScrollBar bar = getVerticalScrollBar();
        double rotation = event.getPreciseWheelRotation();
        boolean canScroll = bar.isVisible() && (rotation < 0
                ? bar.getValue() > bar.getMinimum()
                : bar.getValue() < bar.getMaximum() - bar.getVisibleAmount());
        if (isWheelScrollingEnabled() && !event.isShiftDown() && rotation != 0 && !canScroll) {
            JScrollPane outer = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
            if (outer != null) {
                outer.dispatchEvent(SwingUtilities.convertMouseEvent(this, event, outer));
                event.consume();
                return;
            }
        }
        super.processMouseWheelEvent(event);
    }
}
