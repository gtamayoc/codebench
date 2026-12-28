package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JComponent;
import javax.swing.KeyStroke;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Atajos de OnliCode para mostrar y ocultar sus paneles: Ctrl+B el Explorador, Ctrl+J la Consola y Ctrl+Mayús+N
 * las Notas. Se registran en toda la ventana, así que valen con el foco en el editor, el explorador, las Notas o la
 * consola. Ninguno coincide con los atajos de Notas (Ctrl+S, Z, Y, F, H) ni con los del editor.
 */
final class PanelShortcuts {

    /** Un panel, su tecla y cómo se escribe para el usuario. */
    enum Binding {
        EXPLORER(PanelDock.Panel.EXPLORER, "control B", "Ctrl+B", "shortcut.explorer"),
        CONSOLE(PanelDock.Panel.CONSOLE, "control J", "Ctrl+J", "shortcut.console"),
        NOTES(PanelDock.Panel.NOTES, "control shift N", "Ctrl+Shift+N", "shortcut.notes");

        final PanelDock.Panel panel;
        final String key;
        final String label;
        final String textKey;

        Binding(PanelDock.Panel panel, String key, String label, String textKey) {
            this.panel = panel;
            this.key = key;
            this.label = label;
            this.textKey = textKey;
        }

        KeyStroke keyStroke() {
            return KeyStroke.getKeyStroke(key);
        }

        /** Texto de Ajustes: qué hace la tecla. */
        String description() {
            return Texts.get(textKey);
        }
    }

    private PanelShortcuts() {
    }

    /** Las teclas, en el orden en que se muestran en Ajustes y en la ayuda. */
    static List<Binding> bindings() {
        return Collections.unmodifiableList(Arrays.asList(Binding.EXPLORER, Binding.CONSOLE, Binding.NOTES));
    }

    /** Registra los tres atajos en {@code root} para toda la ventana. */
    static void install(JComponent root, PanelDock dock) {
        for (Binding binding : Binding.values()) {
            Dialogs.onKey(root, JComponent.WHEN_IN_FOCUSED_WINDOW, binding.key, () -> dock.toggle(binding.panel));
        }
    }

    /** Nombre del panel con su atajo, para el tooltip del botón del rail: «Explorador (Ctrl+B)». */
    static String tooltip(String name, Binding binding) {
        return name + " (" + binding.label + ")";
    }
}
