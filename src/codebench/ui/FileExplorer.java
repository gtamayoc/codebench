package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.AppLog;
import codebench.storage.FileNames;

import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Árbol de archivos del proyecto. El disco se lee en segundo plano y al árbol solo se aplican las
 * diferencias, así que actualizarlo conserva las carpetas abiertas, la selección y el desplazamiento.
 */
public final class FileExplorer extends JPanel {

    /** Cambios hechos desde el explorador que afectan al archivo abierto. */
    public interface FileChangeListener {
        void renamed(Path from, Path to);

        void deleted(Path path);

        void failed(String message);
    }

    private final FileTree tree;
    private final DefaultTreeModel treeModel;
    private Path rootPath;
    private Consumer<Path> fileOpenListener = path -> { };
    private FileChangeListener changeListener;
    /** Si el árbol muestra los archivos generados. Lo lee el hilo que escanea el disco. */
    private volatile boolean showGenerated;
    private Consumer<Boolean> showGeneratedListener = shown -> { };
    private boolean scanning;
    private boolean rescan;
    private Path selectAfterScan;

    public FileExplorer() {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);

        treeModel = new DefaultTreeModel(new DefaultMutableTreeNode());
        tree = new FileTree(treeModel);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) showContextMenu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) showContextMenu(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && tree.rowAtY(e.getY()) >= 0) {
                    openSelectedFile();
                }
            }
        });
        Dialogs.onKey(tree, JComponent.WHEN_FOCUSED, "ENTER", this::openSelectedFile);
        Dialogs.onKey(tree, JComponent.WHEN_FOCUSED, "F2", this::renameSelected);
        Dialogs.onKey(tree, JComponent.WHEN_FOCUSED, "F5", this::refresh);
        Dialogs.onKey(tree, JComponent.WHEN_FOCUSED, "DELETE", this::deleteSelected);

        JScrollPane scroll = new JScrollPane(tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SURFACE);
        add(scroll, BorderLayout.CENTER);
    }

    public void setRoot(Path path) {
        rootPath = path;
        treeModel.setRoot(new DefaultMutableTreeNode(new FileEntry(path, true)));
        refresh();
    }

    public void setFileOpenListener(Consumer<Path> listener) {
        fileOpenListener = listener;
    }

    public void setFileChangeListener(FileChangeListener listener) {
        changeListener = listener;
    }

    /** Muestra u oculta los archivos generados (.class, __pycache__, .pyc) y vuelve a leer la carpeta si cambia. */
    public void setShowGenerated(boolean show) {
        if (showGenerated != show) {
            showGenerated = show;
            refresh();
        }
    }

    public boolean isShowGenerated() {
        return showGenerated;
    }

    /** Aviso de que el usuario cambió «Mostrar archivos generados» desde el menú, para guardar la preferencia. */
    public void setShowGeneratedListener(Consumer<Boolean> listener) {
        showGeneratedListener = listener == null ? shown -> { } : listener;
    }

    /** Vuelve a leer la carpeta en segundo plano. Las peticiones seguidas se agrupan. */
    public void refresh() {
        if (rootPath == null) {
            return;
        }
        if (scanning) {
            rescan = true;
            return;
        }
        scanning = true;
        Path scanned = rootPath;
        boolean hideGenerated = !showGenerated;
        new SwingWorker<Snapshot, Void>() {
            @Override
            protected Snapshot doInBackground() {
                return Files.isDirectory(scanned) ? Snapshot.of(scanned, true, hideGenerated) : null;
            }

            @Override
            protected void done() {
                scanning = false;
                try {
                    Snapshot snapshot = get();
                    if (snapshot != null && scanned.equals(rootPath)) {
                        merge((DefaultMutableTreeNode) treeModel.getRoot(), snapshot);
                        tree.expandRow(0);
                        selectPending();
                    }
                } catch (Exception e) {
                    AppLog.error("No se pudo leer la carpeta del proyecto", e);
                }
                if (rescan) {
                    rescan = false;
                    refresh();
                }
            }
        }.execute();
    }

    /** Deja {@code node} igual que la foto del disco, tocando solo lo que cambió. */
    private void merge(DefaultMutableTreeNode node, Snapshot snapshot) {
        Set<FileEntry> wanted = new HashSet<>();
        for (Snapshot child : snapshot.children) {
            wanted.add(child.entry);
        }
        List<Integer> removedIndexes = new ArrayList<>();
        List<Object> removed = new ArrayList<>();
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
            if (!wanted.contains(entryOf(child))) {
                removedIndexes.add(i);
                removed.add(child);
            }
        }
        if (!removed.isEmpty()) {
            for (int i = removedIndexes.size() - 1; i >= 0; i--) {
                node.remove(removedIndexes.get(i));
            }
            treeModel.nodesWereRemoved(node, toArray(removedIndexes), removed.toArray());
        }

        // Lo que queda está en el mismo orden que la foto: basta con insertar lo que falta en su posición.
        List<Integer> inserted = new ArrayList<>();
        for (int i = 0; i < snapshot.children.size(); i++) {
            Snapshot child = snapshot.children.get(i);
            DefaultMutableTreeNode current = i < node.getChildCount()
                    ? (DefaultMutableTreeNode) node.getChildAt(i) : null;
            if (current == null || !child.entry.equals(entryOf(current))) {
                node.insert(build(child), i);
                inserted.add(i);
            }
        }
        if (!inserted.isEmpty()) {
            treeModel.nodesWereInserted(node, toArray(inserted));
        }
        for (int i = 0; i < snapshot.children.size(); i++) {
            if (snapshot.children.get(i).entry.directory && !inserted.contains(i)) {
                merge((DefaultMutableTreeNode) node.getChildAt(i), snapshot.children.get(i));
            }
        }
    }

    private static DefaultMutableTreeNode build(Snapshot snapshot) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(snapshot.entry);
        for (Snapshot child : snapshot.children) {
            node.add(build(child));
        }
        return node;
    }

    private static int[] toArray(List<Integer> values) {
        int[] result = new int[values.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = values.get(i);
        }
        return result;
    }

    private void selectPending() {
        if (selectAfterScan == null) {
            return;
        }
        Path target = selectAfterScan;
        selectAfterScan = null;
        java.util.Enumeration<?> nodes = ((DefaultMutableTreeNode) treeModel.getRoot()).preorderEnumeration();
        while (nodes.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) nodes.nextElement();
            if (entryOf(node).path.equals(target)) {
                TreePath path = new TreePath(node.getPath());
                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
                return;
            }
        }
    }

    private static FileEntry entryOf(DefaultMutableTreeNode node) {
        return (FileEntry) node.getUserObject();
    }

    private void openSelectedFile() {
        FileEntry entry = selectedEntry();
        if (entry != null && !entry.directory) {
            fileOpenListener.accept(entry.path);
        }
    }

    private FileEntry selectedEntry() {
        TreePath sel = tree.getSelectionPath();
        return sel == null ? null : entryOf((DefaultMutableTreeNode) sel.getLastPathComponent());
    }

    private Path selectedDir() {
        FileEntry entry = selectedEntry();
        if (entry == null) return rootPath;
        return entry.directory ? entry.path : entry.path.getParent();
    }

    private void showContextMenu(MouseEvent e) {
        int row = tree.rowAtY(e.getY());
        if (row >= 0) {
            tree.setSelectionRow(row);
        } else {
            tree.clearSelection();
        }
        tree.requestFocusInWindow();

        FileEntry sel = selectedEntry();
        boolean editable = sel != null && !sel.path.equals(rootPath);
        JPopupMenu menu = new JPopupMenu();
        if (sel != null && !sel.directory) {
            menu.add(menuItem(Texts.get("action.open"), "ENTER", this::openSelectedFile));
            menu.addSeparator();
        }
        menu.add(menuItem(Texts.get("onlicode.newFile"), null, this::createFile));
        menu.add(menuItem(Texts.get("onlicode.newFolder"), null, this::createFolder));
        if (editable) {
            menu.addSeparator();
            menu.add(menuItem(Texts.get("onlicode.rename"), "F2", this::renameSelected));
            menu.add(menuItem(Texts.get("onlicode.delete"), "DELETE", this::deleteSelected));
        }
        menu.addSeparator();
        menu.add(menuItem(Texts.get("onlicode.refreshTree"), "F5", this::refresh));
        JCheckBoxMenuItem generated = new JCheckBoxMenuItem(Texts.get("onlicode.showGenerated"), showGenerated);
        generated.addActionListener(ev -> {
            setShowGenerated(generated.isSelected());
            showGeneratedListener.accept(showGenerated);
        });
        menu.add(generated);
        menu.show(tree, e.getX(), e.getY());
    }

    private static JMenuItem menuItem(String text, String key, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        if (key != null) {
            item.setAccelerator(KeyStroke.getKeyStroke(key));
        }
        item.addActionListener(e -> action.run());
        return item;
    }

    private String problemIn(Path dir, String name) {
        String problem = FileNames.problemWithPath(name);
        return problem != null ? problem : Files.exists(dir.resolve(name)) ? Texts.get("name.exists") : null;
    }

    private void createFile() {
        Path dir = selectedDir();
        String name = Prompt.ask(this, Texts.get("onlicode.newFile"), Texts.get("onlicode.fileName"), "",
                Texts.get("action.create"), text -> problemIn(dir, text));
        if (name == null) return;
        Path file = dir.resolve(name);
        try {
            Files.createDirectories(file.getParent());
            Files.createFile(file);
        } catch (IOException e) {
            fail("onlicode.createFailed", file, e);
            return;
        }
        selectAfterScan = file;
        refresh();
        fileOpenListener.accept(file);
    }

    private void createFolder() {
        Path dir = selectedDir();
        String name = Prompt.ask(this, Texts.get("onlicode.newFolder"), Texts.get("onlicode.folderName"), "",
                Texts.get("action.create"), text -> problemIn(dir, text));
        if (name == null) return;
        Path folder = dir.resolve(name);
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            fail("onlicode.createFailed", folder, e);
            return;
        }
        selectAfterScan = folder;
        refresh();
    }

    private void renameSelected() {
        FileEntry entry = selectedEntry();
        if (entry == null || entry.path.equals(rootPath)) return;
        String oldName = entry.toString();
        String newName = Prompt.ask(this, Texts.get("onlicode.rename"), Texts.get("onlicode.renameTo"), oldName,
                Texts.get("onlicode.rename"), text -> {
                    String problem = FileNames.problem(text);
                    // Cambiar solo mayúsculas es válido aunque Windows diga que el archivo ya existe.
                    boolean taken = !text.equalsIgnoreCase(oldName) && Files.exists(entry.path.resolveSibling(text));
                    return problem != null ? problem : taken ? Texts.get("name.exists") : null;
                });
        if (newName == null || newName.equals(oldName)) return;
        Path target = entry.path.resolveSibling(newName);
        try {
            Files.move(entry.path, target);
        } catch (IOException e) {
            fail("onlicode.renameFailed", entry.path, e);
            return;
        }
        selectAfterScan = target;
        refresh();
        if (changeListener != null) {
            changeListener.renamed(entry.path, target);
        }
    }

    private void deleteSelected() {
        FileEntry entry = selectedEntry();
        if (entry == null || entry.path.equals(rootPath)) return;
        if (!Prompt.confirm(this, Texts.get("onlicode.deleteTitle"), deleteConfirmation(entry),
                Texts.get("onlicode.delete"))) {
            return;
        }
        try {
            deleteRecursively(entry.path);
            if (changeListener != null) {
                changeListener.deleted(entry.path);
            }
        } catch (IOException e) {
            fail("onlicode.deleteFailed", entry.path, e);
        }
        refresh();
    }

    /**
     * Texto de la confirmación de borrado. Si el árbol oculta archivos generados y la carpeta los contiene, avisa
     * de que también se borran: el usuario no los ve en la lista.
     */
    String deleteConfirmation(FileEntry entry) {
        int hidden = showGenerated || !entry.directory ? 0 : GeneratedFiles.hiddenFilesIn(entry.path);
        return hidden > 0
                ? Texts.format("onlicode.deleteConfirmHidden", entry.toString(), String.valueOf(hidden))
                : Texts.format("onlicode.deleteConfirm", entry.toString());
    }

    private void fail(String key, Path path, IOException e) {
        AppLog.error("Explorador: " + key + " " + path, e);
        if (changeListener != null) {
            changeListener.failed(Texts.format(key, path.getFileName().toString()));
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            Files.deleteIfExists(dir);
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                deleteRecursively(child);
            }
        }
        Files.deleteIfExists(dir);
    }

    /** Archivo o carpeta. Guarda si es carpeta para no consultar el disco al pintar cada fila. */
    static final class FileEntry {
        final Path path;
        final boolean directory;

        FileEntry(Path path, boolean directory) {
            this.path = path;
            this.directory = directory;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof FileEntry && ((FileEntry) o).path.equals(path)
                    && ((FileEntry) o).path.toString().equals(path.toString())
                    && ((FileEntry) o).directory == directory;
        }

        @Override
        public int hashCode() {
            return path.hashCode();
        }

        @Override
        public String toString() {
            return path.getFileName() != null ? path.getFileName().toString() : path.toString();
        }
    }

    /** Contenido de una carpeta leído del disco: primero carpetas y luego archivos, por nombre. */
    private static final class Snapshot {

        private static final Comparator<Snapshot> ORDER = Comparator
                .comparing((Snapshot s) -> !s.entry.directory)
                .thenComparing(s -> s.entry.toString().toLowerCase())
                .thenComparing(s -> s.entry.toString());

        final FileEntry entry;
        final List<Snapshot> children = new ArrayList<>();

        private Snapshot(FileEntry entry) {
            this.entry = entry;
        }

        static Snapshot of(Path path, boolean directory, boolean hideGenerated) {
            Snapshot snapshot = new Snapshot(new FileEntry(path, directory));
            if (directory) {
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(path)) {
                    for (Path child : stream) {
                        boolean childIsDirectory = Files.isDirectory(child);
                        if (hideGenerated && GeneratedFiles.matches(child, childIsDirectory)) {
                            continue;
                        }
                        snapshot.children.add(of(child, childIsDirectory, hideGenerated));
                    }
                } catch (IOException e) {
                    AppLog.error("No se pudo leer la carpeta " + path, e);
                }
                snapshot.children.sort(ORDER);
            }
            return snapshot;
        }
    }

    /** Árbol con la fila completa resaltada al seleccionar y al pasar el cursor. */
    private static final class FileTree extends JTree {

        private int hoveredRow = -1;

        FileTree(DefaultTreeModel model) {
            super(model);
            setOpaque(false);
            setFont(Theme.UI_SMALL);
            setRowHeight(24);
            setRootVisible(true);
            setShowsRootHandles(true);
            setToggleClickCount(2);
            setCellRenderer(new FileRenderer());
            setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            MouseAdapter hover = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    setHoveredRow(rowAtY(e.getY()));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setHoveredRow(-1);
                }
            };
            addMouseListener(hover);
            addMouseMotionListener(hover);
            // Al seleccionar, el árbol solo repinta el texto: hay que repintar la fila entera.
            addTreeSelectionListener(e -> {
                for (TreePath path : e.getPaths()) {
                    repaintRow(getRowForPath(path));
                }
            });
        }

        int rowAtY(int y) {
            int row = getClosestRowForLocation(0, y);
            Rectangle bounds = row < 0 ? null : getRowBounds(row);
            return bounds != null && y >= bounds.y && y < bounds.y + bounds.height ? row : -1;
        }

        private void setHoveredRow(int row) {
            if (row != hoveredRow) {
                int before = hoveredRow;
                hoveredRow = row;
                repaintRow(before);
                repaintRow(row);
            }
        }

        private void repaintRow(int row) {
            Rectangle bounds = row < 0 ? null : getRowBounds(row);
            if (bounds != null) {
                repaint(0, bounds.y, getWidth(), bounds.height);
            }
        }

        @Override
        protected void processMouseEvent(MouseEvent e) {
            // Un clic en cualquier punto de la fila la selecciona, no solo sobre el texto.
            if (e.getID() == MouseEvent.MOUSE_PRESSED && getRowForLocation(e.getX(), e.getY()) < 0) {
                int row = rowAtY(e.getY());
                Rectangle bounds = row < 0 ? null : getRowBounds(row);
                if (bounds != null && e.getX() > bounds.x + bounds.width) {
                    setSelectionRow(row);
                }
            }
            super.processMouseEvent(e);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.SURFACE);
            g.fillRect(0, 0, getWidth(), getHeight());
            paintRow(g, hoveredRow, Theme.SURFACE_HOVER);
            paintRow(g, getLeadSelectionRow() >= 0 && isRowSelected(getLeadSelectionRow())
                    ? getLeadSelectionRow() : -1, Theme.SELECTION);
            super.paintComponent(g);
        }

        private void paintRow(Graphics g, int row, Color color) {
            Rectangle bounds = row < 0 ? null : getRowBounds(row);
            if (bounds != null) {
                g.setColor(color);
                g.fillRect(0, bounds.y, getWidth(), bounds.height);
            }
        }
    }

    private static final class FileRenderer extends DefaultTreeCellRenderer {

        private static final Color CLEAR = new Color(0, 0, 0, 0);

        FileRenderer() {
            // El fondo lo pinta el árbol en todo el ancho.
            setBackgroundNonSelectionColor(CLEAR);
            setBackgroundSelectionColor(CLEAR);
            setBorderSelectionColor(null);
            setTextNonSelectionColor(Theme.TEXT);
            setTextSelectionColor(Theme.TEXT);
            putClientProperty("html.disable", Boolean.TRUE);
        }

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                       boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            setFont(Theme.UI_SMALL);
            setIconTextGap(6);
            Object entry = ((DefaultMutableTreeNode) value).getUserObject();
            if (entry instanceof FileEntry) {
                setIcon(((FileEntry) entry).directory ? FileIcons.FOLDER : FileIcons.forFile(entry.toString()));
            }
            return this;
        }
    }
}
