import codebench.Main;
import codebench.i18n.Texts;

import javax.swing.AbstractButton;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;

/**
 * Solo para measure.ps1: abre CodeBench como siempre y, pasados dos segundos, pulsa la tarjeta Leet del lanzador desde
 * dentro de la app. En un escritorio sin foco no se puede pulsar desde fuera.
 */
public final class OpenLeet {

    private OpenLeet() {
    }

    public static void main(String[] args) {
        Main.main(args);
        Timer timer = new Timer(2000, event -> {
            for (Frame frame : Frame.getFrames()) {
                AbstractButton card = find(frame, Texts.get("launcher.leet"));
                if (card != null) {
                    card.doClick();
                    return;
                }
            }
        });
        timer.setRepeats(false);
        timer.start();
    }

    private static AbstractButton find(Component component, String name) {
        if (component instanceof AbstractButton
                && name.equals(component.getAccessibleContext().getAccessibleName())) {
            return (AbstractButton) component;
        }
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                AbstractButton found = find(child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
