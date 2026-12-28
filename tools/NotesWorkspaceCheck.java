package codebench.ui;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.Action;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;

/** Regresiones de las pestañas y de la actualización del explorador. Ejecutar con tabs o tree. */
public final class NotesWorkspaceCheck {
    public static void main(String[] args) throws Exception {
        Path project = Files.createTempDirectory("notes-check");
        Path folder = project.resolve("notes");
        try {
            Files.createDirectory(folder);
            if (args[0].equals("tabs")) {
                Files.createFile(folder.resolve("anterior.md"));
                JTree[] tree = new JTree[1];
                FileExplorer[] explorer = new FileExplorer[1];
                SwingUtilities.invokeAndWait(() -> {
                    explorer[0] = new FileExplorer();
                    explorer[0].setRoot(project);
                    tree[0] = treeOf(explorer[0]);
                });
                awaitNode(tree[0], "anterior.md");
                SwingUtilities.invokeAndWait(() -> checkTabs(project, explorer[0]));
                awaitNode(tree[0], "nueva-nota.md");
            } else {
                checkTree(project);
            }
            System.out.println("OK " + args[0]);
        } finally {
            Files.deleteIfExists(folder.resolve("nueva-nota.md"));
            Files.deleteIfExists(folder.resolve("anterior.md"));
            Files.deleteIfExists(folder);
            Files.delete(project);
        }
    }

    private static void checkTabs(Path project, FileExplorer explorer) {
        NotesPanel panel = new NotesPanel(project, null, null, explorer::refresh);
        try {
            panel.load();
            Method close = NotesPanel.class.getDeclaredMethod("closeTab", int.class, boolean.class);
            Method create = NotesPanel.class.getDeclaredMethod("createNote", NoteTemplate.class);
            close.setAccessible(true);
            create.setAccessible(true);
            close.invoke(panel, 1, false);
            create.invoke(panel, NoteTemplate.BLANK);
            java.lang.reflect.Field field = NotesPanel.class.getDeclaredField("tabs");
            field.setAccessible(true);
            int count = ((List<?>) field.get(panel)).size();
            if (count != 2) throw new AssertionError("Pestañas esperadas 2, obtenidas " + count);
            Path previous = project.resolve("notes/anterior.md");
            if (!Files.exists(previous)) throw new AssertionError("Se borró la nota cerrada");
            panel.showNote(previous);
            if (((List<?>) field.get(panel)).size() != 3) throw new AssertionError("Falta la pestaña reabierta");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        } finally {
            panel.stopAutosave();
        }
    }

    private static void checkTree(Path project) throws Exception {
        JTree[] view = new JTree[1];
        SwingUtilities.invokeAndWait(() -> {
            FileExplorer explorer = new FileExplorer();
            explorer.setRoot(project);
            view[0] = treeOf(explorer);
        });
        awaitNode(view[0], "notes");
        Files.createFile(project.resolve("notes/anterior.md"));
        SwingUtilities.invokeAndWait(() -> {
            Object key = view[0].getInputMap().get(KeyStroke.getKeyStroke("F5"));
            Action refresh = key == null ? null : view[0].getActionMap().get(key);
            if (refresh == null) throw new AssertionError("El árbol carece de acción para actualizar");
            refresh.actionPerformed(null);
        });
        awaitNode(view[0], "anterior.md");
    }

    private static JTree treeOf(FileExplorer explorer) {
        JScrollPane scroll = (JScrollPane) explorer.getComponent(0);
        return (JTree) scroll.getViewport().getView();
    }

    private static void awaitNode(JTree tree, String name) throws Exception {
        boolean[] found = {false};
        for (int attempt = 0; attempt < 100; attempt++) {
            SwingUtilities.invokeAndWait(() -> {
                DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
                found[0] = java.util.Collections.list(root.preorderEnumeration()).stream()
                        .anyMatch(node -> name.equals(node.toString()));
            });
            if (found[0]) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Falta en el árbol " + name);
    }
}
