package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

/** Comprueba la rueda sobre el bloque de código que aparece al final de una nota. */
public final class NotesScrollCheck {
    public static void main(String[] args) throws Exception {
        Path project = Files.createTempDirectory("notes-scroll-");
        Path note = project.resolve("notes.md");
        try {
            for (String code : new String[]{"example", "example ".repeat(80)}) {
                Files.writeString(note, "Paragraph.\n\n".repeat(16) + "```\n" + code + "\n```\n\nEnd.\n");
                SwingUtilities.invokeAndWait(() -> check(project, code.length() > 80));
            }
            System.out.println("OK rueda en vista previa y dividida, con líneas cortas y largas");
        } finally {
            Files.deleteIfExists(note);
            Files.delete(project);
        }
    }

    private static void check(Path project, boolean wideLine) {
        Theme.install();
        NotesPanel panel = new NotesPanel(project, null, null);
        panel.setSize(720, 380);
        panel.addNotify();
        try {
            panel.load();
            for (String key : new String[]{"onlicode.modePreview", "onlicode.modeSplit"}) {
                ToggleChip mode = (ToggleChip) find(panel, c -> c instanceof ToggleChip
                        && Texts.get(key).equals(((ToggleChip) c).getText()));
                mode.doClick(0);
                panel.validate();
                JTextArea code = (JTextArea) find(panel, c -> c instanceof JTextArea);
                if (code == null) throw new AssertionError("Falta el bloque de código en " + key);
                JScrollPane block = enclosingScrollPane(code);
                JScrollPane page = enclosingScrollPane(block);
                checkPage(page, code, block, wideLine);
            }
        } finally {
            panel.stopAutosave();
            panel.removeNotify();
        }
    }

    private static void checkPage(JScrollPane page, JTextArea code, JScrollPane block, boolean wideLine) {
        JScrollBar bar = page.getVerticalScrollBar();
        int end = bar.getMaximum() - bar.getVisibleAmount();
        if (end <= 0) throw new AssertionError("La nota debe desbordar la vista");
        JViewport viewport = page.getViewport();
        while (bar.getValue() < end) {
            int before = bar.getValue();
            int x = viewport.getWidth() / 2;
            int y = viewport.getHeight() - 12;
            Component target = SwingUtilities.getDeepestComponentAt(viewport, x, y);
            wheel(target, SwingUtilities.convertPoint(viewport, x, y, target), 1, 0);
            if (bar.getValue() <= before) {
                throw new AssertionError("Rueda detenida en " + before + "/" + end
                        + " sobre " + target.getClass().getSimpleName());
            }
        }

        Point inCode = new Point(4, 4);
        if (!viewport.getViewRect().contains(SwingUtilities.convertPoint(code, inCode, viewport.getView()))) {
            throw new AssertionError("El bloque de código debe quedar visible al final");
        }
        JScrollBar horizontal = block.getHorizontalScrollBar();
        if (wideLine) {
            wheel(code, inCode, 1, InputEvent.SHIFT_DOWN_MASK);
            if (horizontal.getValue() == 0 || bar.getValue() != end) {
                throw new AssertionError("Mayús+rueda debe desplazar la línea larga en horizontal");
            }
        }
        int left = horizontal.getValue();
        wheel(code, inCode, -1, 0);
        if (bar.getValue() >= end || horizontal.getValue() != left) {
            throw new AssertionError("La rueda sobre el código debe subir por la nota");
        }
    }

    private static void wheel(Component target, Point at, int direction, int modifiers) {
        target.dispatchEvent(new MouseWheelEvent(target, MouseWheelEvent.MOUSE_WHEEL,
                System.currentTimeMillis(), modifiers, at.x, at.y, 0, 0, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, direction));
    }

    private static JScrollPane enclosingScrollPane(Component child) {
        return (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, child);
    }

    private static Component find(Component component, Predicate<Component> predicate) {
        if (predicate.test(component)) return component;
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                Component match = find(child, predicate);
                if (match != null) return match;
            }
        }
        return null;
    }
}
