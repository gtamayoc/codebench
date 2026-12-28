package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.Action;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Atajos de panel de OnliCode (Ctrl+B Explorador, Ctrl+J Consola, Ctrl+Mayús+N Notas), sin ventana:
 * <ul>
 *   <li>Cada tecla queda registrada para toda la ventana y alterna su panel, y solo ese.</li>
 *   <li>Ningún componente de los cuatro paneles (editor, explorador, Notas y consola) usa esas teclas por su
 *       cuenta, así que el foco en cualquiera de ellos no las intercepta.</li>
 *   <li>No pisan los atajos de la ventana ni los de Notas.</li>
 *   <li>Los tooltips del rail llevan el atajo y los textos existen en español e inglés.</li>
 * </ul>
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.PanelShortcutsCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class PanelShortcutsCheck {

    private static final String[] TAKEN = {
            "control ENTER", "control shift ENTER", "control F2", "control S", "control L", "control F", "control H",
            "control Z", "control Y", "control shift Z", "control V", "control shift C", "F1", "F2", "F5", "DELETE"};

    public static void main(String[] args) throws Exception {
        Path project = Files.createTempDirectory("panel-shortcuts-");
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    run(project);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } finally {
            try (Stream<Path> files = Files.walk(project)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        System.out.println("OK PanelShortcutsCheck");
    }

    private static void run(Path project) throws Exception {
        Theme.install();
        List<PanelShortcuts.Binding> bindings = PanelShortcuts.bindings();
        expect(bindings.size() == 3, "debe haber tres atajos de panel");

        // 1. Cada tecla alterna su panel y solo ese.
        JPanel explorer = new JPanel();
        JPanel editor = new JPanel();
        JPanel notes = new JPanel();
        JPanel console = new JPanel();
        PanelDock dock = new PanelDock(explorer, editor, () -> notes, console, true, false, false);
        JRootPane root = new JRootPane();
        PanelShortcuts.install(root, dock);
        // El panel esperado de cada tecla se escribe aquí, no se lee de PanelShortcuts: así un cruce se nota.
        Object[][] expectedPanels = {
                {"control B", PanelDock.Panel.EXPLORER}, {"control J", PanelDock.Panel.CONSOLE},
                {"control shift N", PanelDock.Panel.NOTES}};
        for (Object[] expectation : expectedPanels) {
            KeyStroke key = KeyStroke.getKeyStroke((String) expectation[0]);
            PanelDock.Panel target = (PanelDock.Panel) expectation[1];
            boolean listed = false;
            for (PanelShortcuts.Binding binding : bindings) {
                listed |= binding.keyStroke().equals(key);
            }
            expect(listed, expectation[0] + " debe ser uno de los atajos de panel");
            boolean[] before = visibility(dock);
            press(root, key);
            boolean[] after = visibility(dock);
            for (PanelDock.Panel panel : PanelDock.Panel.values()) {
                boolean expected = panel == target ? !before[panel.ordinal()] : before[panel.ordinal()];
                expect(after[panel.ordinal()] == expected,
                        expectation[0] + " debe alternar solo " + target + " (" + panel + ": "
                                + before[panel.ordinal()] + " → " + after[panel.ordinal()] + ")");
            }
            press(root, key);
            expect(visibility(dock)[target.ordinal()] == before[target.ordinal()],
                    expectation[0] + " pulsada dos veces deja el panel como estaba");
        }

        // 2. Las teclas valen en toda la ventana.
        for (PanelShortcuts.Binding binding : bindings) {
            expect(root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(binding.keyStroke()) != null,
                    binding.label + " debe estar registrada para toda la ventana");
        }

        // 3. Los paneles no usan esas teclas: con el foco dentro, no interceptan el atajo.
        List<JComponent> panels = new ArrayList<>();
        panels.add(new CodeEditor(""));
        panels.add(new ConsoleView(""));
        panels.add(new NotesPanel(project, null, null));
        panels.add(new FileExplorer());
        for (JComponent panel : panels) {
            List<Component> all = new ArrayList<>();
            flatten(panel, all);
            for (Component component : all) {
                if (!(component instanceof JComponent)) {
                    continue;
                }
                for (PanelShortcuts.Binding binding : bindings) {
                    KeyStroke key = binding.keyStroke();
                    for (int condition : new int[] {JComponent.WHEN_FOCUSED,
                            JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT}) {
                        InputMap map = ((JComponent) component).getInputMap(condition);
                        expect(map == null || map.get(key) == null,
                                panel.getClass().getSimpleName() + ": " + component.getClass().getSimpleName()
                                        + " usa " + binding.label + " (condición " + condition + ")");
                    }
                    if (component instanceof JTextComponent) {
                        expect(((JTextComponent) component).getKeymap().getAction(key) == null,
                                panel.getClass().getSimpleName() + ": el teclado de "
                                        + component.getClass().getSimpleName() + " usa " + binding.label);
                    }
                }
            }
        }

        // 4. No pisan las teclas ya usadas.
        for (PanelShortcuts.Binding binding : bindings) {
            for (String taken : TAKEN) {
                expect(!binding.keyStroke().equals(KeyStroke.getKeyStroke(taken)),
                        binding.label + " coincide con " + taken);
            }
            for (PanelShortcuts.Binding other : bindings) {
                expect(binding == other || !binding.keyStroke().equals(other.keyStroke()),
                        binding.label + " coincide con " + other.label);
            }
        }

        // 5. Tooltips y textos.
        for (PanelShortcuts.Binding binding : bindings) {
            String tooltip = PanelShortcuts.tooltip("Panel", binding);
            expect(tooltip.equals("Panel (" + binding.label + ")"), "el tooltip lleva el atajo: " + tooltip);
            expect(!binding.description().equals(binding.textKey), "falta el texto " + binding.textKey);
        }
        expect(Texts.get("shortcut.explorer").contains("Explor") && Texts.get("shortcut.notes").length() > 10,
                "textos de los atajos");
    }

    private static boolean[] visibility(PanelDock dock) {
        boolean[] values = new boolean[PanelDock.Panel.values().length];
        for (PanelDock.Panel panel : PanelDock.Panel.values()) {
            values[panel.ordinal()] = dock.isVisible(panel);
        }
        return values;
    }

    /** Pulsa la tecla como lo haría la ventana: busca la acción registrada y la ejecuta. */
    private static void press(JRootPane root, KeyStroke key) {
        Object name = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(key);
        expect(name != null, "la tecla " + key + " no está registrada");
        Action action = root.getActionMap().get(name);
        expect(action != null, "la tecla " + key + " no tiene acción");
        action.actionPerformed(new ActionEvent(root, ActionEvent.ACTION_PERFORMED, "key"));
    }

    private static void flatten(Component component, List<Component> into) {
        into.add(component);
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                flatten(child, into);
            }
        }
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
