package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeModel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

/**
 * El Explorador de OnliCode oculta los archivos generados (.class, __pycache__, .pyc) y los muestra a petición. El
 * filtro actúa sobre el árbol, no sobre el disco, y la confirmación de borrado avisa de lo oculto que se llevará.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.ExplorerFilterCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class ExplorerFilterCheck {

    private static final String[] GENERATED = {
            "Main.class", "Keep.CLASS", "script.pyc", "sub/Util.class", "sub/__pycache__",
            "sub/__pycache__/util.cpython-39.pyc", "sub/__pycache__/notas.txt"};
    private static final String[] VISIBLE = {
            "Main.java", "notes.md", "script.py", "classy.txt", "class", "sub", "sub/Util.java", "sub/pyc.txt"};

    public static void main(String[] args) throws Exception {
        Theme.install();
        Path project = Files.createTempDirectory("explorer-filter-");
        try {
            for (String file : new String[] {"Main.java", "notes.md", "script.py", "classy.txt", "class", "Main.class",
                    "Keep.CLASS", "script.pyc", "sub/Util.java", "sub/pyc.txt", "sub/Util.class",
                    "sub/__pycache__/util.cpython-39.pyc", "sub/__pycache__/notas.txt"}) {
                Path path = project.resolve(file);
                Files.createDirectories(path.getParent());
                Files.write(path, "x".getBytes(StandardCharsets.UTF_8));
            }
            check(project);
        } finally {
            try (Stream<Path> files = Files.walk(project)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        System.out.println("OK ExplorerFilterCheck");
    }

    private static void check(Path project) throws Exception {
        FileExplorer explorer = onEdt(FileExplorer::new);
        expect(!explorer.isShowGenerated(), "por defecto los archivos generados no se muestran");
        onEdt(() -> {
            explorer.setRoot(project);
            return null;
        });

        waitUntil(() -> names(explorer, project).contains("sub/Util.java"), "el árbol se llena");
        Set<String> names = names(explorer, project);
        for (String visible : VISIBLE) {
            expect(names.contains(visible), "debe verse " + visible + " (hay " + names + ")");
        }
        for (String generated : GENERATED) {
            expect(!names.contains(generated), "debe estar oculto " + generated);
        }
        for (String generated : GENERATED) {
            expect(Files.exists(project.resolve(generated)), "el filtro no toca el disco: " + generated);
        }

        onEdt(() -> {
            explorer.setShowGenerated(true);
            return null;
        });
        waitUntil(() -> names(explorer, project).contains("Main.class"), "al mostrarlos aparecen");
        names = names(explorer, project);
        for (String generated : GENERATED) {
            expect(names.contains(generated), "con «Mostrar archivos generados» debe verse " + generated);
        }

        onEdt(() -> {
            explorer.setShowGenerated(false);
            return null;
        });
        waitUntil(() -> !names(explorer, project).contains("Main.class"), "al ocultarlos desaparecen");
        names = names(explorer, project);
        for (String visible : VISIBLE) {
            expect(names.contains(visible), "tras ocultar de nuevo debe verse " + visible);
        }

        FileExplorer.FileEntry sub = new FileExplorer.FileEntry(project.resolve("sub"), true);
        FileExplorer.FileEntry main = new FileExplorer.FileEntry(project.resolve("Main.java"), false);
        expect(onEdt(() -> explorer.deleteConfirmation(sub))
                        .equals(Texts.format("onlicode.deleteConfirmHidden", "sub", "3")),
                "borrar una carpeta con 3 archivos generados ocultos lo dice");
        expect(onEdt(() -> explorer.deleteConfirmation(main)).equals(Texts.format("onlicode.deleteConfirm", "Main.java")),
                "borrar un archivo visible usa el aviso de siempre");
        onEdt(() -> {
            explorer.setShowGenerated(true);
            return null;
        });
        expect(onEdt(() -> explorer.deleteConfirmation(sub)).equals(Texts.format("onlicode.deleteConfirm", "sub")),
                "con los generados a la vista, el aviso de siempre");

        expect(GeneratedFiles.matches(Path.of("A.CLASS"), false), "las mayúsculas no importan");
        expect(!GeneratedFiles.matches(Path.of("__pycache__"), false), "un archivo llamado __pycache__ no es la carpeta");
        expect(!GeneratedFiles.matches(Path.of("x.class"), true), "una carpeta llamada x.class no es un generado");
        expect(!GeneratedFiles.matches(Path.of("pyc"), false), "«pyc» sin punto no es un .pyc");
    }

    /** Rutas relativas de todos los nodos del árbol, con «/». */
    private static Set<String> names(FileExplorer explorer, Path project) {
        try {
            return onEdt(() -> {
                JTree tree = (JTree) ((JScrollPane) explorer.getComponent(0)).getViewport().getView();
                TreeModel model = tree.getModel();
                Set<String> names = new TreeSet<>();
                collect((DefaultMutableTreeNode) model.getRoot(), project, names);
                return names;
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void collect(DefaultMutableTreeNode node, Path project, Set<String> names) {
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
            Path path = ((FileExplorer.FileEntry) child.getUserObject()).path;
            names.add(project.relativize(path).toString().replace('\\', '/'));
            collect(child, project, names);
        }
    }

    private static void waitUntil(Callable<Boolean> condition, String what) throws Exception {
        long end = System.currentTimeMillis() + 8000;
        while (System.currentTimeMillis() < end) {
            if (condition.call()) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Tiempo agotado: " + what);
    }

    private static <T> T onEdt(Callable<T> work) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return work.call();
        }
        Object[] result = new Object[1];
        Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                result[0] = work.call();
            } catch (Throwable e) {
                failure[0] = e;
            }
        });
        if (failure[0] instanceof Error) {
            throw (Error) failure[0];
        }
        if (failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
