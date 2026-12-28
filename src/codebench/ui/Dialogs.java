package codebench.ui;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Comportamiento común de las ventanas sin marco: cabecera, arrastre y teclas. */
final class Dialogs {

    private Dialogs() {
    }

    /** Cabecera con título y botón de cerrar, que además permite mover la ventana. */
    static JPanel header(JDialog dialog, String title) {
        return header(dialog, title, dialog::dispose);
    }

    static JPanel header(JDialog dialog, String title, Runnable onClose) {
        JLabel label = new JLabel(title);
        label.setFont(Theme.DIALOG_TITLE);
        label.setForeground(Theme.TEXT);
        label.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(new WindowControl(WindowControl.Kind.CLOSE, onClose));

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.SURFACE);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        header.add(label, BorderLayout.CENTER);
        header.add(controls, BorderLayout.EAST);
        draggable(dialog, header);
        return header;
    }

    /** Centra en vertical un grupo de controles dentro de una barra. FlowLayout los deja pegados arriba. */
    static JPanel centered(JComponent group) {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setOpaque(false);
        wrapper.add(group);
        return wrapper;
    }

    static void draggable(Window window, JComponent handle) {
        MouseAdapter drag = new MouseAdapter() {
            private Point offset = new Point();

            @Override
            public void mousePressed(MouseEvent e) {
                Point screen = e.getLocationOnScreen();
                offset = new Point(screen.x - window.getX(), screen.y - window.getY());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                Point screen = e.getLocationOnScreen();
                window.setLocation(screen.x - offset.x, screen.y - offset.y);
            }
        };
        handle.addMouseListener(drag);
        handle.addMouseMotionListener(drag);
    }

    /** Asocia una tecla a una acción. {@code condition} es una de las constantes de JComponent. */
    static void onKey(JComponent component, int condition, String key, Runnable action) {
        String name = "cb-key-" + key;
        component.getInputMap(condition).put(KeyStroke.getKeyStroke(key), name);
        component.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    static void closeOnEscape(JDialog dialog) {
        onKey(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, "ESCAPE", dialog::dispose);
    }
}
