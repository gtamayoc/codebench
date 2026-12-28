package codebench.ui;

import codebench.i18n.Texts;
import codebench.notes.Markdown;
import codebench.notes.MarkdownFormat;
import codebench.notes.NoteStats;
import codebench.notes.NotesHistory;
import codebench.notes.NotesStore;
import codebench.notes.TextSearch;
import codebench.storage.AppLog;
import codebench.storage.OnliCodeState;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.ComponentView;
import javax.swing.text.DefaultCaret;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.Position;
import javax.swing.text.StyleConstants;
import javax.swing.text.View;
import javax.swing.text.ViewFactory;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Notas del proyecto: pestañas de {proyecto}/notes.md y {proyecto}/notes/*.md, cabecera con los modos, área de texto
 * y vista previa. Cargar no marca las notas como modificadas; tras el último cambio se guardan 700 ms después.
 */
public final class NotesPanel extends JPanel {

    private static final int SAVE_DELAY_MS = 700;
    private static final int PREVIEW_DELAY_MS = 300;
    /** Tiempo sin pulsar antes de repintar el resaltado. */
    private static final int HIGHLIGHT_DELAY_MS = 150;
    private static final int MAX_UNDO_STEPS = 200;
    /** Prefijo de los enlaces de las casillas: {@code task:N}, con N el número de línea desde 0. */
    private static final String TASK_PREFIX = "task:";

    /** Edición: solo el editor. Dividida: editor y vista. Vista previa: solo la vista. */
    private enum Mode { EDIT, SPLIT, PREVIEW }

    private final NotesStore store;
    /** Ruta del proyecto: clave de sus preferencias de paneles. */
    private final String projectPath;
    private final Runnable fileCreated;
    private final OnliCodeState state;
    private final RootPaneContainer window;
    private final NotesTabs tabStrip = new NotesTabs(new TabsListener());
    /** Pestañas abiertas, con notes.md siempre en la primera posición. */
    private final List<NoteTab> tabs = new ArrayList<>();
    private final NotesArea notesArea = new NotesArea();
    private final JScrollPane editorScroll = scroll(notesArea);
    private final JEditorPane preview = new JEditorPane();
    private final JScrollPane previewScroll = scroll(preview);
    private final JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
    private final JPanel body = new JPanel(new BorderLayout());
    private final ToggleChip editChip = modeChip(Texts.get("onlicode.modeEdit"));
    private final ToggleChip splitChip = modeChip(Texts.get("onlicode.modeSplit"));
    private final ToggleChip previewChip = modeChip(Texts.get("onlicode.modePreview"));
    private final OptionsButton optionsButton = new OptionsButton(Texts.get("onlicode.notesOptions"));
    private final NotesOptionsMenu optionsMenu = new NotesOptionsMenu(optionsButton, new OptionsListener());
    private final NewNoteMenu newNoteMenu = new NewNoteMenu(this::createNote);
    private final FormatBar formatBar = new FormatBar(this::format);
    private final FindBar findBar = new FindBar(new FindListener());
    /** Barra de formato y de búsqueda, encima del editor. No aparece en la Vista previa. */
    private final JPanel editorTop = new JPanel(new BorderLayout());
    /** Barra de Buscar abierta con Ctrl+F o Ctrl+H. */
    private boolean findOpen;
    /** Inicio de la coincidencia seleccionada en la nota activa, o -1. */
    private int findMatch = -1;
    /** Barra de estado: contadores de la nota activa y su estado de guardado. */
    private final NotesStatusBar statusBar = new NotesStatusBar();
    /** Pestaña que se está escribiendo ahora mismo, o null. Mientras tanto, el estado dice «Guardando…». */
    private NoteTab savingTab;
    private static final DateTimeFormatter SAVED_TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private final Timer saveTimer;
    private final Timer previewTimer;
    private final Timer highlightTimer;
    /** Mientras el historial restaura un estado o una casilla cambia, sus cambios no se anotan como pasos del usuario. */
    private boolean restoring;
    private NotesPalette palette;
    private Mode mode = Mode.EDIT;
    /**
     * La vista previa ya muestra el texto de la nota activa con el kit y la paleta actuales, generada para el modo
     * {@link #previewMode}. Cualquier cambio de texto, de nota, de paleta, de letra o de tamaño del panel la deja de
     * servir.
     */
    private boolean previewCurrent;
    private Mode previewMode;
    private int previewRenders;
    private boolean hasContent;
    /** Pestaña cuyo documento está en el área de texto. */
    private NoteTab active;

    /**
     * @param projectPath carpeta del proyecto, donde están las notas
     * @param state preferencias de la aplicación; si es null, el fondo claro dura solo esta sesión
     * @param window ventana que muestra los avisos de error al guardar
     */
    public NotesPanel(Path projectPath, OnliCodeState state, RootPaneContainer window) {
        this(projectPath, state, window, () -> {});
    }

    NotesPanel(Path projectPath, OnliCodeState state, RootPaneContainer window, Runnable fileCreated) {
        super(new BorderLayout());
        this.fileCreated = fileCreated;
        this.store = new NotesStore(projectPath);
        this.projectPath = projectPath.toString();
        this.state = state != null ? state : OnliCodeState.inMemory();
        this.window = window;
        palette = this.state.isNotesLight() ? NotesPalette.LIGHT : NotesPalette.DARK;
        saveTimer = new Timer(SAVE_DELAY_MS, e -> save());
        saveTimer.setRepeats(false);
        previewTimer = new Timer(PREVIEW_DELAY_MS, e -> renderPreview());
        previewTimer.setRepeats(false);
        highlightTimer = new Timer(HIGHLIGHT_DELAY_MS, e -> highlightActive());
        highlightTimer.setRepeats(false);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                // El HTML se coloca para el ancho que tenía: con otro ancho hay que volver a generarlo al mostrarlo.
                previewCurrent = false;
            }
        });

        preview.setEditable(false);
        preview.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        if (preview.getCaret() instanceof DefaultCaret) {
            // La vista no se edita: al regenerarla, el cursor no debe desplazarla.
            ((DefaultCaret) preview.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        }
        preview.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                String href = linkAt(e.getPoint());
                if (href != null && href.startsWith(TASK_PREFIX)) {
                    // La casilla cambia con el primer clic; el segundo de un doble clic no la cambia otra vez.
                    if (e.getClickCount() == 1) {
                        toggleTask(href);
                    }
                } else if (e.getClickCount() == 1 && href != null) {
                    openLink(href);
                } else if (e.getClickCount() == 2 && href == null) {
                    // Doble clic fuera de enlaces y casillas: vuelve a Edición.
                    setMode(Mode.EDIT);
                }
            }
        });

        split.setBorder(BorderFactory.createEmptyBorder());
        split.setBackground(Theme.BACKGROUND);
        split.setDividerSize(6);
        split.setContinuousLayout(true);
        split.setResizeWeight(0.5);

        notesArea.setFont(editorFont());
        applyPalette(palette);
        setOpaque(false);
        body.setOpaque(false);
        body.add(editorScroll, BorderLayout.CENTER);
        editorTop.setOpaque(false);
        formatBar.setVisible(this.state.getPanelPrefs(this.projectPath).isFormatBarVisible());
        editorTop.add(formatBar, BorderLayout.NORTH);
        editorTop.add(findBar, BorderLayout.SOUTH);
        findBar.setVisible(false);
        body.add(editorTop, BorderLayout.NORTH);
        // Una sola fila: las pestañas a la izquierda (se desplazan si no caben) y los modos con «⋯» a la derecha.
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(tabStrip, BorderLayout.CENTER);
        top.add(buildControls(), BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        add(statusBar, BorderLayout.SOUTH);

        // Con el foco en el panel, Ctrl+S gana al atajo de la ventana.
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control S", this::saveFromKeyboard);
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control Z", this::undo);
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control Y", this::redo);
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control shift Z", this::redo);
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control F", () -> openFind(false));
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "control H", () -> openFind(true));
        syncModeChips();
    }

    /**
     * Abre las pestañas del proyecto: notes.md siempre, y luego notes/*.md. Queda activa notes.md; si no existe y hay
     * notas en notes/, la primera. No marca las notas como modificadas ni escribe archivos.
     */
    public void load() {
        tabs.clear();
        active = null;
        Set<String> opened = new HashSet<>();
        opened.add(identity(store.rootFile()));
        tabs.add(readTab(store.rootFile(), true));
        try {
            for (Path file : store.extraFiles()) {
                if (opened.add(identity(file))) {
                    tabs.add(readTab(file, false));
                }
            }
        } catch (IOException e) {
            AppLog.error("No se pudo listar la carpeta de notas", e);
            Toast.show(window, StateIcon.ERROR, Texts.format("onlicode.loadFailed", NotesStore.FOLDER_NAME + "/"));
        }
        int first = !Files.isRegularFile(store.rootFile()) && tabs.size() > 1 ? 1 : 0;
        tabStrip.setTabs(stripTabs(), first);
        showTab(tabs.get(first));
    }

    /** Si el archivo es una nota de este proyecto (notes.md o un .md directo de notes/). */
    public boolean isNote(Path file) {
        return store.isNote(file);
    }

    /** Activa la nota elegida en el explorador y abre su pestaña si estaba cerrada. */
    public void showNote(Path file) {
        if (tabs.isEmpty()) {
            load();
        }
        int index = indexOf(file);
        if (index < 0) {
            if (!save()) {
                return;
            }
            openNewTab(file);
        } else if (tabs.get(index) != active) {
            switchTo(index);
        }
        focusContent();
    }

    /**
     * Crea una nota desde una plantilla y la abre en una pestaña nueva, en Edición, con el cursor al final del título.
     * Antes guarda la nota activa: si no se puede, no crea nada. Notes.md y las demás notas no se tocan.
     */
    private void createNote(NoteTemplate template) {
        if (!saveTab(active)) {
            return;
        }
        Path file;
        try {
            file = store.create(template.baseName, template.text());
        } catch (IOException e) {
            AppLog.error("No se pudo crear la nota " + template.baseName, e);
            Toast.show(window, StateIcon.ERROR,
                    Texts.format("onlicode.noteCreateFailed", NotesStore.FOLDER_NAME + "/" + template.baseName + ".md"));
            return;
        }
        if (mode != Mode.EDIT) {
            applyMode(Mode.EDIT);
        }
        openNewTab(file);
        fileCreated.run();
        notesArea.setCaretPosition(template.titleEnd());
        focusContent();
    }

    /** El «+»: abre o cierra el menú de plantillas. Con teclado y el menú abierto, Enter activa la plantilla resaltada. */
    private void newNoteRequested() {
        boolean keyboard = EventQueue.getCurrentEvent() instanceof KeyEvent;
        if (newNoteMenu.isOpen()) {
            if (keyboard) {
                newNoteMenu.activateHighlighted();
            } else {
                newNoteMenu.close();
            }
            return;
        }
        if (!newNoteMenu.closedByThisClick()) {
            newNoteMenu.open(tabStrip.addButton(), keyboard);
        }
    }

    /** Posición de la pestaña de un archivo, o -1 si no tiene pestaña. */
    private int indexOf(Path file) {
        String id = identity(file);
        for (int i = 0; i < tabs.size(); i++) {
            if (identity(tabs.get(i).file).equals(id)) {
                return i;
            }
        }
        return -1;
    }

    /** Guarda los documentos con cambios. Devuelve false si alguno no se pudo: su texto sigue en el panel. */
    public boolean save() {
        saveTimer.stop();
        boolean saved = true;
        for (NoteTab tab : tabs) {
            saved &= saveTab(tab);
        }
        return saved;
    }

    /** Cancela el autoguardado y la vista pendiente. La ventana lo llama al cerrarse. */
    public void stopAutosave() {
        saveTimer.stop();
        previewTimer.stop();
        highlightTimer.stop();
    }

    /** Un cambio en el documento {@code tab}. Solo la pestaña activa reprograma el autoguardado y la vista. */
    private void onEdited(NoteTab tab) {
        tab.dirty = true;
        if (tab != active) {
            return;
        }
        previewCurrent = false;
        if (findOpen) {
            refreshFind();
        }
        refreshStatus();
        saveTimer.restart();
        highlightTimer.restart();
        hasContent = !text(notesArea.getDocument()).isBlank();
        if (mode == Mode.SPLIT && hasContent) {
            previewTimer.restart();
        }
        if (!hasContent && mode != Mode.EDIT) {
            // Fuera del evento del documento: no se cambia la jerarquía de componentes mientras se notifica.
            SwingUtilities.invokeLater(this::enforceContent);
        }
        syncModeChips();
    }

    /** Un cambio en el documento de una pestaña. Lo anota en su historial, salvo los que hace el propio deshacer. */
    private void changed(NoteTab tab, boolean insert, DocumentEvent e) {
        if (insert) {
            tab.styleDirty.inserted(e.getOffset(), e.getLength());
        } else {
            tab.styleDirty.removed(e.getOffset(), e.getLength());
        }
        if (!restoring) {
            String after = text(tab.document);
            int offset = e.getOffset();
            int length = e.getLength();
            boolean newline = insert && after.substring(offset, offset + length).indexOf('\n') >= 0;
            tab.history.change(insert, offset, length, newline, after);
        }
        onEdited(tab);
    }

    /** Ctrl+Z: deshace el último paso de la nota activa. El resaltado no crea pasos. */
    private void undo() {
        if (active != null) {
            restore(active.history.undo(text(active.document), notesArea.getCaretPosition()));
        }
    }

    /** Ctrl+Y o Ctrl+Mayús+Z: rehace el paso deshecho de la nota activa. */
    private void redo() {
        if (active != null) {
            restore(active.history.redo(text(active.document), notesArea.getCaretPosition()));
        }
    }

    /** Pone en el documento un estado del historial. Sus cambios no se anotan: ya están en el historial. */
    private void restore(NotesHistory.Snapshot state) {
        if (state == null) {
            return;
        }
        restoring = true;
        try {
            active.document.remove(0, active.document.getLength());
            active.document.insertString(0, state.text, null);
        } catch (BadLocationException e) {
            throw new IllegalStateException("Rango fuera del documento", e);
        } finally {
            restoring = false;
        }
        notesArea.setCaretPosition(Math.min(state.caret, active.document.getLength()));
        highlightActive();
    }

    /**
     * Repinta el resaltado de la nota activa. Va 150 ms después de la última pulsación y al mostrar una nota. Pinta
     * el documento entero si nunca se pintó con esta paleta; si no, solo lo editado desde la última vez, y nada si no
     * se editó nada.
     */
    private void highlightActive() {
        NoteTab tab = active;
        if (tab == null) {
            return;
        }
        if (tab.styledWith != palette) {
            MarkdownStyler.apply(tab.document, palette);
        } else if (!tab.styleDirty.isEmpty()) {
            MarkdownStyler.applyEdited(tab.document, palette, tab.styleDirty.from(), tab.styleDirty.to());
        } else {
            return;
        }
        tab.styledWith = palette;
        tab.styleDirty.clear();
    }

    /**
     * Un botón de la barra de formato: cambia la selección o el cursor de la nota activa. Es un solo paso de deshacer
     * y pasa por el autoguardado.
     */
    private void format(MarkdownFormat.Action action) {
        if (active == null || !notesArea.isEditable()) {
            return;
        }
        String before = text(notesArea.getDocument());
        int start = notesArea.getSelectionStart();
        int end = notesArea.getSelectionEnd();
        String placeholder;
        if (action == MarkdownFormat.Action.CODE_BLOCK) {
            placeholder = Texts.get("onlicode.fmtCode");
        } else if (action == MarkdownFormat.Action.TABLE) {
            placeholder = Texts.get("onlicode.fmtColumn");
        } else {
            placeholder = Texts.get("onlicode.fmtText");
        }
        MarkdownFormat.Edit edit = MarkdownFormat.apply(action, before, start, end, placeholder);
        if (!edit.text.equals(before)) {
            replaceText(before, edit.text, start);
            notesArea.select(edit.selStart, edit.selEnd);
        }
        notesArea.requestFocusInWindow();
    }

    /**
     * Cambia el documento de la nota activa por {@code after} como un solo paso de deshacer. Los cambios de
     * {@code replaceChanged} no se anotan uno a uno: el paso es el texto de antes y el de después.
     */
    private void replaceText(String before, String after, int caret) {
        if (after.equals(before)) {
            return;
        }
        restoring = true;
        try {
            replaceChanged(active.document, before, after);
        } catch (BadLocationException e) {
            throw new IllegalStateException("Rango fuera del documento", e);
        } finally {
            restoring = false;
        }
        active.history.record(after, caret);
        highlightActive();
    }

    // ── Buscar y reemplazar ─────────────────────────────────────────

    /**
     * Ctrl+F abre la barra con «Buscar»; Ctrl+H, además, la fila de «Reemplazar». Desde la Vista previa pasa a Edición.
     * No hace nada sin nota editable.
     */
    private void openFind(boolean replace) {
        if (active == null || active.error != null) {
            return;
        }
        if (mode == Mode.PREVIEW) {
            setMode(Mode.EDIT);
            if (mode != Mode.EDIT) {
                return;
            }
        }
        findOpen = true;
        findBar.showReplace(replace);
        findBar.setVisible(true);
        Dialogs.onKey(this, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, "ESCAPE", this::closeFind);
        body.revalidate();
        findBar.focusQuery();
        findQueryChanged();
    }

    /** Esc o «Cerrar»: oculta la barra y devuelve el foco al contenido. */
    private void closeFind() {
        if (findOpen) {
            hideFind();
            focusContent();
        }
    }

    /** Oculta la barra sin mover el foco. Esc deja de actuar mientras la barra está cerrada. */
    private void hideFind() {
        if (!findOpen) {
            return;
        }
        findOpen = false;
        findMatch = -1;
        findBar.setVisible(false);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).remove(KeyStroke.getKeyStroke("ESCAPE"));
        body.revalidate();
    }

    /** Coincidencias de la consulta en la nota activa, de izquierda a derecha. */
    private List<Integer> findStarts() {
        return TextSearch.starts(text(notesArea.getDocument()), findBar.query());
    }

    /** La consulta cambió: selecciona la primera coincidencia desde el cursor, si la hay. */
    private void findQueryChanged() {
        if (!findOpen) {
            return;
        }
        findMatch = -1;
        List<Integer> starts = findStarts();
        selectMatch(TextSearch.nextFrom(starts, notesArea.getSelectionStart()), starts);
    }

    /** Siguiente (o Anterior) a partir de la coincidencia actual, con vuelta al principio (o al final). */
    private void findStep(boolean forward) {
        if (!findOpen) {
            return;
        }
        List<Integer> starts = findStarts();
        int target;
        if (forward) {
            target = TextSearch.nextFrom(starts, findMatch < 0 ? notesArea.getSelectionStart() : findMatch + 1);
        } else {
            target = TextSearch.previousBefore(starts, findMatch < 0 ? notesArea.getSelectionStart() : findMatch);
        }
        selectMatch(target, starts);
    }

    /** Selecciona la coincidencia que empieza en {@code start} y actualiza el contador. Con -1 no hay nada que seleccionar. */
    private void selectMatch(int start, List<Integer> starts) {
        findMatch = start;
        if (start >= 0) {
            notesArea.select(start, start + findBar.query().length());
        }
        showCount(starts);
    }

    /** Tras un cambio de texto: mantiene la coincidencia actual si sigue existiendo, o toma la siguiente. No mueve la selección. */
    private void refreshFind() {
        List<Integer> starts = findStarts();
        if (starts.isEmpty()) {
            findMatch = -1;
        } else if (!starts.contains(findMatch)) {
            findMatch = TextSearch.nextFrom(starts, findMatch < 0 ? notesArea.getSelectionStart() : findMatch);
        }
        showCount(starts);
    }

    private void showCount(List<Integer> starts) {
        if (starts.isEmpty()) {
            findBar.setCount(findBar.query().isEmpty() ? "" : Texts.get("onlicode.findNone"));
        } else {
            findBar.setCount(Texts.format("onlicode.findCount",
                    TextSearch.countBefore(starts, findMatch) + 1, starts.size()));
        }
    }

    /**
     * «Reemplazar»: si la selección es una coincidencia, la cambia y pasa a la siguiente; si no, solo selecciona la
     * siguiente coincidencia.
     */
    private void replaceCurrent() {
        if (!findOpen || !notesArea.isEditable()) {
            return;
        }
        List<Integer> starts = findStarts();
        int length = findBar.query().length();
        int from = notesArea.getSelectionStart();
        boolean onMatch = starts.contains(from) && notesArea.getSelectionEnd() - from == length;
        if (!onMatch) {
            selectMatch(TextSearch.nextFrom(starts, from), starts);
            return;
        }
        String before = text(notesArea.getDocument());
        String replacement = findBar.replacement();
        replaceText(before, before.substring(0, from) + replacement + before.substring(from + length), from);
        int after = from + replacement.length();
        List<Integer> left = findStarts();
        int next = TextSearch.nextFrom(left, after);
        if (next >= 0) {
            selectMatch(next, left);
        } else {
            findMatch = -1;
            notesArea.select(after, after);
            showCount(left);
        }
    }

    /** «Reemplazar todo»: un solo paso de deshacer. Después, selecciona la primera coincidencia desde la primera sustitución. */
    private void replaceEverywhere() {
        if (!findOpen || !notesArea.isEditable()) {
            return;
        }
        String query = findBar.query();
        String before = text(notesArea.getDocument());
        List<Integer> starts = TextSearch.starts(before, query);
        if (starts.isEmpty()) {
            showCount(starts);
            return;
        }
        replaceText(before, TextSearch.replaceAll(before, query, findBar.replacement()), starts.get(0));
        notesArea.setCaretPosition(starts.get(0));
        findQueryChanged();
    }

    /** Acciones de la barra de Buscar y reemplazar. */
    private final class FindListener implements FindBar.Listener {
        @Override
        public void queryChanged() {
            findQueryChanged();
        }

        @Override
        public void next() {
            findStep(true);
        }

        @Override
        public void previous() {
            findStep(false);
        }

        @Override
        public void replaceOne() {
            replaceCurrent();
        }

        @Override
        public void replaceAll() {
            replaceEverywhere();
        }

        @Override
        public void close() {
            closeFind();
        }
    }

    /** Cambia en el documento solo el tramo que difiere de {@code before}: el resto conserva sus atributos. */
    private static void replaceChanged(Document doc, String before, String after) throws BadLocationException {
        int max = Math.min(before.length(), after.length());
        int prefix = 0;
        while (prefix < max && before.charAt(prefix) == after.charAt(prefix)) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < max - prefix
                && before.charAt(before.length() - 1 - suffix) == after.charAt(after.length() - 1 - suffix)) {
            suffix++;
        }
        int removed = before.length() - prefix - suffix;
        if (removed > 0) {
            doc.remove(prefix, removed);
        }
        String inserted = after.substring(prefix, after.length() - suffix);
        if (!inserted.isEmpty()) {
            doc.insertString(prefix, inserted, null);
        }
    }

    /** Ctrl+S: guarda y, si estaba en Edición con contenido, muestra la Vista previa. */
    private void saveFromKeyboard() {
        if (mode == Mode.EDIT && hasContent) {
            setMode(Mode.PREVIEW);
        } else {
            save();
        }
    }

    /** Cambia de modo. Antes guarda los cambios pendientes; si no se puede guardar, el modo no cambia. */
    private void setMode(Mode target) {
        boolean available = target == Mode.EDIT || hasContent;
        if (target != mode && available && save()) {
            applyMode(target);
        }
        syncModeChips();
    }

    /** Sin contenido no hay Dividida ni Vista previa: el panel vuelve a Edición. */
    private void enforceContent() {
        if (!hasContent && mode != Mode.EDIT) {
            applyMode(Mode.EDIT);
        }
    }

    /** Coloca el contenido del modo indicado. No guarda: lo hace quien cambia de modo. */
    private void applyMode(Mode target) {
        Point editorView = editorScroll.getViewport().getViewPosition();
        if (target == Mode.PREVIEW) {
            hideFind();
        }
        mode = target;
        previewTimer.stop();
        split.setLeftComponent(null);
        split.setRightComponent(null);
        body.removeAll();
        if (target == Mode.SPLIT) {
            split.setLeftComponent(editorScroll);
            split.setRightComponent(previewScroll);
            body.add(split, BorderLayout.CENTER);
        } else {
            body.add(target == Mode.PREVIEW ? previewScroll : editorScroll, BorderLayout.CENTER);
        }
        if (target != Mode.EDIT) {
            // Se reutiliza la vista solo si es la del mismo modo, con el mismo texto y el mismo ancho de panel.
            if (!previewCurrent || previewMode != target) {
                renderPreview();
            }
            previewScroll.getViewport().setViewPosition(new Point());
        }
        syncModeChips();
        if (target != Mode.PREVIEW) {
            body.add(editorTop, BorderLayout.NORTH);
        }
        body.validate();
        if (target != Mode.PREVIEW) {
            editorScroll.getViewport().setViewPosition(editorView);
        }
        body.repaint();
        if (target == Mode.PREVIEW) {
            preview.requestFocusInWindow();
        } else {
            notesArea.requestFocusInWindow();
        }
    }

    /** Vuelve a generar la vista con el texto actual y conserva su desplazamiento. */
    private void renderPreview() {
        renderPreview(previewScroll.getViewport().getViewPosition());
    }

    /** Genera la vista con el texto actual y deja el desplazamiento indicado. */
    private void renderPreview(Point view) {
        preview.setText(Markdown.toHtml(text(notesArea.getDocument())));
        previewScroll.validate();
        previewScroll.getViewport().setViewPosition(view);
        previewCurrent = true;
        previewMode = mode;
        previewRenders++;
    }

    /** Cuántas veces se generó la vista previa. Lo leen las comprobaciones sin ventana. */
    int previewRenders() {
        return previewRenders;
    }

    /**
     * Aplica una paleta a Edición y Vista previa. Solo cambia colores y regenera la vista: el texto, el cursor,
     * la posición de desplazamiento y el estado de modificado no se tocan.
     */
    private void applyPalette(NotesPalette next) {
        palette = next;
        notesArea.setPalette(next);
        formatBar.setPalette(next);
        findBar.setPalette(next);
        statusBar.setPalette(next);
        highlightActive();
        editorScroll.getViewport().setBackground(next.bg());
        previewScroll.getViewport().setBackground(next.bg());
        preview.setBackground(next.bg());
        preview.setForeground(next.text());
        rebuildPreview();
    }

    /** Genera el kit de la vista con la paleta y la letra actuales, y la vuelve a pintar conservando su desplazamiento. */
    private void rebuildPreview() {
        Point view = previewScroll.getViewport().getViewPosition();
        preview.setEditorKit(new PreviewKit(palette, viewFamily(), () -> setMode(Mode.EDIT)));
        previewCurrent = false;
        if (mode != Mode.EDIT) {
            // En Edición la vista no se ve: se genera al entrar en Dividida o Vista previa.
            renderPreview(view);
        }
    }

    /** Letra de la Edición: la guardada si está instalada; si no, Theme.MONO. */
    private Font editorFont() {
        String family = state.getNotesEditorFont();
        return family != null && Theme.isInstalled(family)
                ? new Font(family, Font.PLAIN, Theme.MONO.getSize()) : Theme.MONO;
    }

    /** Familia de la Vista previa: la guardada si está instalada; si no, la de Theme.UI_FONT. */
    private String viewFamily() {
        String family = state.getNotesViewFont();
        return family != null && Theme.isInstalled(family) ? family : Theme.UI_FONT.getFamily();
    }

    /** Cambia la letra de la Edición, la guarda y la aplica sin mover el texto ni el desplazamiento. */
    private void setEditorFont(String family) {
        state.setNotesEditorFont(family);
        state.save();
        Point view = editorScroll.getViewport().getViewPosition();
        notesArea.setFont(editorFont());
        editorScroll.validate();
        editorScroll.getViewport().setViewPosition(view);
    }

    /** Cambia la letra de la Vista previa y la guarda. La Edición no cambia. */
    private void setViewFont(String family) {
        state.setNotesViewFont(family);
        state.save();
        rebuildPreview();
    }

    /** Muestra u oculta la barra de formato. La preferencia es del proyecto y queda guardada. */
    private void setFormatBarVisible(boolean visible) {
        state.getPanelPrefs(projectPath).setFormatBarVisible(visible);
        state.save();
        formatBar.setVisible(visible);
        editorTop.revalidate();
        body.revalidate();
        body.repaint();
    }

    /** Si la barra de formato está a la vista. Lo leen las comprobaciones sin ventana. */
    boolean formatBarVisible() {
        return formatBar.isVisible();
    }

    /** Acciones del menú «⋯» sobre las preferencias de notas. */
    private final class OptionsListener implements NotesOptionsMenu.Listener {

        @Override
        public void lightChanged(boolean light) {
            setLightBackground(light);
        }

        @Override
        public void formatBarChanged(boolean visible) {
            setFormatBarVisible(visible);
        }

        @Override
        public void editorFontChosen(String family) {
            setEditorFont(family);
        }

        @Override
        public void viewFontChosen(String family) {
            setViewFont(family);
        }
    }

    /** Cambia el fondo de las notas y lo guarda en la preferencia. No marca las notas como modificadas. */
    private void setLightBackground(boolean light) {
        if (light == state.isNotesLight()) {
            return;
        }
        state.setNotesLight(light);
        state.save();
        applyPalette(light ? NotesPalette.LIGHT : NotesPalette.DARK);
    }

    private void syncModeChips() {
        splitChip.setEnabled(hasContent);
        previewChip.setEnabled(hasContent);
        chipOf(mode).setSelected(true);
    }

    private ToggleChip chipOf(Mode m) {
        if (m == Mode.SPLIT) {
            return splitChip;
        }
        return m == Mode.PREVIEW ? previewChip : editChip;
    }

    /** Dirección del enlace bajo el punto de la vista previa, o null si no hay enlace. Las casillas son enlaces task:N. */
    private String linkAt(Point point) {
        if (!(preview.getDocument() instanceof HTMLDocument)) {
            return null;
        }
        int offset = preview.viewToModel2D(point);
        if (offset < 0) {
            return null;
        }
        Element element = ((HTMLDocument) preview.getDocument()).getCharacterElement(offset);
        Object anchor = element.getAttributes().getAttribute(HTML.Tag.A);
        if (!(anchor instanceof AttributeSet)) {
            return null;
        }
        Object href = ((AttributeSet) anchor).getAttribute(HTML.Attribute.HREF);
        return href == null ? null : href.toString();
    }

    /**
     * Cambia la casilla de la línea del enlace {@code task:N}: solo su carácter, como cualquier cambio del
     * editor, así que pasa por el autoguardado. La vista se regenera conservando su desplazamiento.
     */
    private void toggleTask(String href) {
        if (!notesArea.isEditable()) {
            return;
        }
        int line;
        try {
            line = Integer.parseInt(href.substring(TASK_PREFIX.length()));
        } catch (NumberFormatException e) {
            return;
        }
        String text = text(notesArea.getDocument());
        int at = Markdown.taskBoxOffset(text, line);
        if (at < 0) {
            return;
        }
        // Una casilla es un solo paso de deshacer: el borrado y la escritura de la marca cuentan como uno.
        restoring = true;
        try {
            active.document.remove(at, 1);
            active.document.insertString(at, text.charAt(at) == ' ' ? "x" : " ", null);
        } catch (BadLocationException e) {
            throw new IllegalStateException("Rango fuera del documento", e);
        } finally {
            restoring = false;
        }
        active.history.record(text(notesArea.getDocument()), at);
        renderPreview();
    }

    /** Abre un enlace http o https en el navegador, fuera del hilo de la interfaz. Si no se puede, avisa con un Toast. */
    private void openLink(String href) {
        if (!href.startsWith("http://") && !href.startsWith("https://")) {
            return;
        }
        Thread opener = new Thread(() -> {
            try {
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    throw new UnsupportedOperationException("El sistema no ofrece abrir el navegador");
                }
                Desktop.getDesktop().browse(new URI(href));
            } catch (IOException | URISyntaxException | RuntimeException e) {
                AppLog.error("No se pudo abrir un enlace de las notas", e);
                SwingUtilities.invokeLater(() -> Toast.show(window, StateIcon.WARNING, Texts.get("onlicode.linkFailed")));
            }
        }, "notes-open-link");
        opener.setDaemon(true);
        opener.start();
    }

    /**
     * Muestra el documento de una pestaña. Guarda el cursor y la vista del anterior y restaura los de este.
     * Cambia el modo solo si la nota está vacía y el modo era Dividida o Vista previa (regla de US-006).
     */
    private void showTab(NoteTab next) {
        if (active != null) {
            active.caret = notesArea.getCaretPosition();
            active.view = editorScroll.getViewport().getViewPosition();
        }
        active = next;
        previewCurrent = false;
        notesArea.setDocument(next.document);
        highlightActive();
        notesArea.setEditable(next.error == null);
        formatBar.setEditable(next.error == null);
        if (next.error != null) {
            notesArea.showError(next.error);
        } else {
            notesArea.clearError();
        }
        hasContent = !text(notesArea.getDocument()).isBlank();
        tabStrip.select(tabs.indexOf(next));
        enforceContent();
        if (mode != Mode.EDIT) {
            renderPreview(new Point());
        }
        notesArea.setCaretPosition(Math.min(next.caret, next.document.getLength()));
        editorScroll.validate();
        editorScroll.getViewport().setViewPosition(next.view);
        if (findOpen) {
            findQueryChanged();
        }
        refreshStatus();
        syncModeChips();
    }

    /** El usuario pulsa una pestaña. Guarda el documento que deja; si no se puede guardar, se queda en él. */
    private void switchTo(int index) {
        NoteTab next = tabs.get(index);
        if (next == active) {
            return;
        }
        if (!saveTab(active)) {
            tabStrip.select(tabs.indexOf(active));
            return;
        }
        showTab(next);
        focusContent();
    }

    /**
     * Cierra una pestaña de notes/. No borra su archivo. Si tiene cambios y no se pueden guardar, sigue abierta.
     * Si era la activa, pasa a la anterior. Con teclado, el foco vuelve a la franja; con ratón, al editor.
     */
    private void closeTab(int index, boolean keyboard) {
        NoteTab tab = tabs.get(index);
        if (tab.root) {
            return;
        }
        if (!saveTab(tab)) {
            tabStrip.select(tabs.indexOf(active));
            return;
        }
        boolean wasActive = tab == active;
        tabs.remove(index);
        if (wasActive) {
            active = null;
            tabStrip.setTabs(stripTabs(), index - 1);
            showTab(tabs.get(index - 1));
        } else {
            tabStrip.setTabs(stripTabs(), tabs.indexOf(active));
        }
        if (keyboard) {
            tabStrip.focusSelected();
        } else {
            focusContent();
        }
    }

    /** Actualiza la barra de estado con los contadores de la nota activa y su estado de guardado. */
    private void refreshStatus() {
        if (active == null) {
            statusBar.setText("");
            return;
        }
        String source = text(active.document);
        statusBar.setText(Texts.format("onlicode.statusLine",
                countText(NoteStats.words(source), "onlicode.statusWords", "onlicode.statusWordOne"),
                countText(NoteStats.chars(source), "onlicode.statusChars", "onlicode.statusCharOne"),
                saveState(active)));
    }

    private static String countText(int count, String plural, String singular) {
        return count == 1 ? Texts.get(singular) : Texts.format(plural, count);
    }

    /** «Guardando…», «Error al guardar», «Sin guardar» o «Guardado hh:mm», según el estado de la pestaña. */
    private String saveState(NoteTab tab) {
        if (tab == savingTab) {
            return Texts.get("onlicode.statusSaving");
        }
        if (tab.saveFailed) {
            return Texts.get("onlicode.statusError");
        }
        if (tab.dirty || tab.savedAt == null) {
            return Texts.get("onlicode.statusUnsaved");
        }
        return Texts.format("onlicode.statusSaved", SAVED_TIME.format(tab.savedAt));
    }

    /** Cuándo se escribió el archivo por última vez; null si no existe o no se puede consultar. */
    private Instant savedTime(Path file) {
        try {
            return Files.isRegularFile(file) ? store.lastModified(file) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** Guarda un documento si tiene cambios. Si no se puede, avisa y devuelve false. Muestra «Guardando…» mientras escribe. */
    private boolean saveTab(NoteTab tab) {
        if (!tab.dirty) {
            return true;
        }
        savingTab = tab;
        refreshStatus();
        // La escritura bloquea el hilo de la interfaz: el estado se pinta antes de empezar.
        statusBar.paintImmediately(0, 0, statusBar.getWidth(), statusBar.getHeight());
        try {
            boolean creating = Files.notExists(tab.file);
            store.write(tab.file, text(tab.document));
            if (creating) fileCreated.run();
            tab.dirty = false;
            tab.saveFailed = false;
            tab.savedAt = Instant.now();
            return true;
        } catch (IOException e) {
            tab.saveFailed = true;
            AppLog.error("No se pudieron guardar las notas " + tab.file, e);
            Toast.show(window, StateIcon.ERROR, Texts.format("onlicode.saveFailed", tab.name));
            return false;
        } finally {
            savingTab = null;
            refreshStatus();
        }
    }

    private void openNewTab(Path file) {
        int index = 1;
        while (index < tabs.size() && NotesStore.BY_NAME.compare(tabs.get(index).file, file) < 0) {
            index++;
        }
        tabs.add(index, readTab(file, false));
        tabStrip.setTabs(stripTabs(), index);
        showTab(tabs.get(index));
    }

    private NoteTab readTab(Path file, boolean root) {
        NoteTab tab = new NoteTab(file, root, store.displayName(file));
        if (Files.isRegularFile(file)) {
            try {
                tab.document.insertString(0, store.read(file), null);
            } catch (IOException | BadLocationException e) {
                // Si no se ha podido leer, la pestaña queda sin guardar: escribir aquí borraría las notas que ya existen.
                AppLog.error("No se pudieron leer las notas " + file, e);
                tab.error = Texts.format("onlicode.loadFailed", tab.name);
            }
        }
        tab.savedAt = tab.error == null ? savedTime(file) : null;
        tab.history.reset(text(tab.document));
        tab.document.addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) { changed(tab, true, e); }
            @Override
            public void removeUpdate(DocumentEvent e) { changed(tab, false, e); }
            @Override
            public void changedUpdate(DocumentEvent e) {}
        });
        return tab;
    }

    /** Identidad del archivo: su ruta real, así un enlace o una diferencia de mayúsculas no abre el mismo archivo dos veces. */
    private static String identity(Path file) {
        try {
            return file.toRealPath().toString();
        } catch (IOException e) {
            return file.toAbsolutePath().normalize().toString();
        }
    }

    private static String text(Document document) {
        try {
            return document.getText(0, document.getLength());
        } catch (BadLocationException e) {
            throw new IllegalStateException("Rango fuera del documento", e);
        }
    }

    /** Lleva el foco al contenido del modo actual: el editor, o la vista en Vista previa. */
    private void focusContent() {
        if (mode == Mode.PREVIEW) {
            preview.requestFocusInWindow();
        } else {
            notesArea.requestFocusInWindow();
        }
    }

    private List<NotesTabs.Tab> stripTabs() {
        List<NotesTabs.Tab> strip = new ArrayList<>();
        for (NoteTab tab : tabs) {
            strip.add(new NotesTabs.Tab(tab.title, tab.name, !tab.root));
        }
        return strip;
    }

    /** Un documento abierto en una pestaña. Solo la pestaña activa puede tener cambios sin guardar. */
    private static final class NoteTab {

        final Path file;
        /** Nombre en la franja: el del archivo. */
        final String title;
        /** Ruta relativa al proyecto, para avisos y sugerencias: {@code notes.md} o {@code notes/nombre.md}. */
        final String name;
        final boolean root;
        final DefaultStyledDocument document = new DefaultStyledDocument();
        /** Pasos de deshacer de esta nota. */
        final NotesHistory history = new NotesHistory(MAX_UNDO_STEPS);
        /** Lo editado desde la última vez que se pintó el resaltado de este documento. */
        final DirtyRange styleDirty = new DirtyRange();
        /** Paleta con la que se pintó el documento por última vez; null si nunca se pintó. */
        NotesPalette styledWith;
        /** Motivo por el que no se puede leer el archivo; null si se leyó. Una pestaña con error no se escribe. */
        String error;
        boolean dirty;
        /** Cuándo se escribió por última vez; null si el archivo no existe o no se puede leer. */
        Instant savedAt;
        /** La última escritura falló: el estado dice «Error al guardar» hasta que una escritura salga bien. */
        boolean saveFailed;
        /** Cursor y vista de la última vez que se dejó la pestaña. */
        int caret;
        Point view = new Point();

        NoteTab(Path file, boolean root, String name) {
            this.file = file;
            this.title = file.getFileName().toString();
            this.name = name;
            this.root = root;
        }
    }

    /** Acciones de la franja. Con teclado, al cerrar el foco vuelve a la franja; con ratón, al editor. */
    private final class TabsListener implements NotesTabs.Listener {

        @Override
        public void selected(int index) {
            switchTo(index);
        }

        @Override
        public void closeRequested(int index) {
            closeTab(index, EventQueue.getCurrentEvent() instanceof KeyEvent);
        }

        @Override
        public void addRequested() {
            newNoteRequested();
        }
    }

    /** Los modos (Editar, Dividida, Vista previa) y «⋯»: van a la derecha de la fila de pestañas. */
    private JPanel buildControls() {
        ButtonGroup group = new ButtonGroup();
        JPanel modes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 1, 0));
        modes.setOpaque(false);
        modes.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 6));
        editChip.addActionListener(e -> setMode(Mode.EDIT));
        splitChip.addActionListener(e -> setMode(Mode.SPLIT));
        previewChip.addActionListener(e -> setMode(Mode.PREVIEW));
        for (ToggleChip chip : new ToggleChip[] {editChip, splitChip, previewChip}) {
            Dialogs.onKey(chip, JComponent.WHEN_FOCUSED, "ENTER", chip::doClick);
            group.add(chip);
            modes.add(chip);
        }

        optionsButton.addActionListener(e -> toggleOptions());
        Dialogs.onKey(optionsButton, JComponent.WHEN_FOCUSED, "ENTER", this::enterOnOptions);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(modes);
        controls.add(optionsButton);
        // Sin esto, el mínimo de la cabecera empuja el divisor de Notas y estrecha la consola a 780 px.
        controls.setMinimumSize(controls.getPreferredSize());

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.SURFACE);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        header.add(controls, BorderLayout.CENTER);
        return header;
    }

    /** Abre o cierra el menú «⋯». Con teclado, el primer elemento queda resaltado para que Enter lo active. */
    private void toggleOptions() {
        if (optionsMenu.isOpen()) {
            optionsMenu.close();
            return;
        }
        if (optionsMenu.closedByThisClick()) {
            return;
        }
        optionsMenu.refresh(state.isNotesLight(), formatBar.isVisible(), editorFont().getFamily(), viewFamily());
        optionsMenu.open(EventQueue.getCurrentEvent() instanceof KeyEvent);
    }

    /** Enter abre el menú o, si ya está abierto, abre el submenú resaltado o activa el elemento resaltado. */
    private void enterOnOptions() {
        if (optionsMenu.isOpen()) {
            optionsMenu.activateHighlighted();
        } else {
            toggleOptions();
        }
    }

    private static ToggleChip modeChip(String text) {
        ToggleChip chip = new ToggleChip(text, false);
        chip.setToolTipText(null); // ToggleChip propone «Mostrar u ocultar…», que aquí no aplica.
        return chip;
    }

    private static JScrollPane scroll(JComponent view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(Theme.SURFACE);
        return sp;
    }

    /** Notas del proyecto. La sugerencia se pinta: antes era texto real y había que borrarla para escribir. */
    private static final class NotesArea extends JTextPane {

        private String hint = Texts.get("onlicode.notesPlaceholder");
        private boolean failed;
        private NotesPalette palette = NotesPalette.DARK;

        NotesArea() {
            setFont(Theme.MONO);
            setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
            getAccessibleContext().setAccessibleName(Texts.get("onlicode.notes"));
        }

        /** Fondo, texto, cursor, selección y sugerencia, según la paleta. */
        void setPalette(NotesPalette next) {
            palette = next;
            setBackground(next.bg());
            setForeground(next.text());
            setSelectedTextColor(next.text());
            setCaretColor(next.caret());
            setSelectionColor(next.selection());
            repaint();
        }

        /** Muestra el error en lugar de la sugerencia mientras el área esté vacía. */
        void showError(String message) {
            hint = message;
            failed = true;
            repaint();
        }

        /** Quita el error y vuelve a mostrar la sugerencia. */
        void clearError() {
            hint = Texts.get("onlicode.notesPlaceholder");
            failed = false;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() > 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(Theme.UI_SMALL);
                g2.setColor(failed ? palette.error() : palette.muted());
                g2.drawString(hint, 12, 8 + g2.getFontMetrics().getAscent());
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Kit de la Vista previa. Hoja propia, sin los estilos por defecto de Swing (su CSS trae colores
     * literales): no comparte reglas con la ayuda y todos los colores salen de {@link NotesPalette}.
     */
    private static final class PreviewKit extends HTMLEditorKit {

        private final StyleSheet sheet = new StyleSheet();
        private final ViewFactory factory;

        PreviewKit(NotesPalette palette, String viewFamily, Runnable onCodeDoubleClick) {
            for (String rule : rules(palette, viewFamily)) {
                sheet.addRule(rule);
            }
            factory = new PreviewFactory(palette, onCodeDoubleClick);
        }

        @Override
        public StyleSheet getStyleSheet() {
            return sheet;
        }

        @Override
        public ViewFactory getViewFactory() {
            return factory;
        }

        /** Reglas de la vista. Los colores salen de la paleta; el texto, de la letra elegida; el código, siempre de Theme.MONO. */
        private static List<String> rules(NotesPalette p, String viewFamily) {
            String text = hex(p.text());
            String heading = hex(p.heading());
            String muted = hex(p.muted());
            String link = hex(p.link());
            String code = hex(p.codeBg());
            String rule = hex(p.rule());
            return Arrays.asList(
                    "body { color: " + text + "; background-color: " + hex(p.bg())
                            + "; font-family: " + viewFamily
                            + "; font-size: 13px; margin-left: 0; margin-right: 0; }",
                    "p { margin-top: 4px; margin-bottom: 8px; }",
                    "li p, td p { margin-top: 0; margin-bottom: 0; }",
                    "h1 { font-size: 22px; font-weight: bold; color: " + heading + "; margin-top: 12px; margin-bottom: 8px; }",
                    "h2 { font-size: 18px; font-weight: bold; color: " + heading + "; margin-top: 12px; margin-bottom: 6px; }",
                    "h3 { font-size: 16px; font-weight: bold; color: " + heading + "; margin-top: 10px; margin-bottom: 4px; }",
                    "h4 { font-size: 14px; font-weight: bold; color: " + heading + "; margin-top: 8px; margin-bottom: 4px; }",
                    "h5 { font-size: 13px; font-weight: bold; color: " + heading + "; margin-top: 8px; margin-bottom: 4px; }",
                    "h6 { font-size: 12px; font-weight: bold; color: " + heading + "; margin-top: 8px; margin-bottom: 4px; }",
                    "b, strong { font-weight: bold; }",
                    "i, em { font-style: italic; }",
                    "s, strike { text-decoration: line-through; }",
                    "a { color: " + link + "; text-decoration: underline; }",
                    "code { font-family: " + Theme.MONO.getFamily() + "; font-size: 12px; background-color: " + code + "; }",
                    "pre { margin-top: 4px; margin-bottom: 8px; }",
                    "blockquote { margin-top: 4px; margin-bottom: 8px; margin-left: 18px; margin-right: 0; color: " + muted + "; }",
                    "ul, ol { margin-top: 4px; margin-bottom: 8px; margin-left: 50px; margin-right: 0; }",
                    "ul ul, ul ol, ol ul, ol ol { margin-top: 0; margin-bottom: 0; margin-left: 25px; }",
                    "ul li, ol li { margin-top: 0; margin-bottom: 0; margin-left: 0; margin-right: 0; }",
                    "ul { list-style-type: disc; }",
                    "ul ul { list-style-type: circle; }",
                    "ul ul ul { list-style-type: square; }",
                    "ol { list-style-type: decimal; }",
                    "table { margin-top: 4px; margin-bottom: 8px; }",
                    "tr { text-align: left; }",
                    "th, td { border-width: 1px; border-style: solid; border-color: " + rule + "; text-align: left;"
                            + " padding-top: 2px; padding-bottom: 2px; padding-left: 4px; padding-right: 4px; }",
                    "th { font-weight: bold; color: " + heading + "; }");
        }

        private static String hex(Color color) {
            return String.format("#%06X", color.getRGB() & 0xFFFFFF);
        }
    }

    /** Vistas propias de la Vista previa: bloques de código con desplazamiento, líneas en RULE y casillas pintadas. */
    private static final class PreviewFactory extends HTMLEditorKit.HTMLFactory {

        private final NotesPalette palette;
        private final Runnable onCodeDoubleClick;

        PreviewFactory(NotesPalette palette, Runnable onCodeDoubleClick) {
            this.palette = palette;
            this.onCodeDoubleClick = onCodeDoubleClick;
        }

        @Override
        public View create(Element elem) {
            Object name = elem.getAttributes().getAttribute(StyleConstants.NameAttribute);
            if (name == HTML.Tag.PRE) {
                return new CodeBlockView(elem, palette, onCodeDoubleClick);
            }
            if (name == HTML.Tag.HR) {
                return new RuleView(elem, palette.rule());
            }
            Boolean checked = taskBoxChecked(elem);
            if (checked != null) {
                return new TaskBoxView(elem, palette.caret(), checked);
            }
            return super.create(elem);
        }

        /** Estado de la casilla si {@code elem} es el texto «[ ]» o «[x]» de un enlace task:N; si no, null. */
        private static Boolean taskBoxChecked(Element elem) {
            if (!elem.isLeaf()) {
                return null;
            }
            Object anchor = elem.getAttributes().getAttribute(HTML.Tag.A);
            if (!(anchor instanceof AttributeSet)) {
                return null;
            }
            Object href = ((AttributeSet) anchor).getAttribute(HTML.Attribute.HREF);
            if (href == null || !href.toString().startsWith(TASK_PREFIX)) {
                return null;
            }
            try {
                String text = elem.getDocument().getText(elem.getStartOffset(), elem.getEndOffset() - elem.getStartOffset());
                if (text.length() == 3 && text.charAt(0) == '[' && text.charAt(2) == ']' && " xX".indexOf(text.charAt(1)) >= 0) {
                    return text.charAt(1) != ' ';
                }
            } catch (BadLocationException e) {
                // Sin texto legible no hay casilla: se pinta como texto normal.
            }
            return null;
        }
    }

    /**
     * Bloque de código: un JScrollPane con desplazamiento horizontal. Una línea larga no ensancha la vista
     * ni se corta; la vista sigue ajustando el texto normal al ancho del panel.
     */
    private static final class CodeBlockView extends ComponentView {

        private final NotesPalette palette;
        private final Runnable onDoubleClick;

        CodeBlockView(Element elem, NotesPalette palette, Runnable onDoubleClick) {
            super(elem);
            this.palette = palette;
            this.onDoubleClick = onDoubleClick;
        }

        @Override
        protected Component createComponent() {
            JTextArea code = new JTextArea(codeText(getElement()));
            code.setEditable(false);
            code.setFocusable(false);
            code.setFont(Theme.MONO);
            code.setForeground(palette.text());
            code.setBackground(palette.codeBg());
            code.setSelectionColor(palette.selection());
            code.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

            JScrollPane scroll = new NestedScrollPane(code);
            scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.getViewport().setBackground(palette.codeBg());

            JPanel block = new JPanel(new BorderLayout()) {
                @Override
                public Dimension getPreferredSize() {
                    // Alto del texto más la barra horizontal, que se reserva para que no tape la última línea.
                    int bar = scroll.getHorizontalScrollBar().getPreferredSize().height;
                    return new Dimension(0, code.getPreferredSize().height + bar + 12);
                }
            };
            block.setOpaque(false);
            block.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
            block.add(scroll, BorderLayout.CENTER);

            MouseAdapter twice = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1) {
                        onDoubleClick.run();
                    }
                }
            };
            code.addMouseListener(twice);
            scroll.getViewport().addMouseListener(twice);
            return block;
        }

        @Override
        public float getPreferredSpan(int axis) {
            // Con el ancho del texto, toda la vista pasaría a desplazarse en horizontal.
            return axis == X_AXIS ? 0f : super.getPreferredSpan(axis);
        }

        @Override
        public float getMinimumSpan(int axis) {
            return axis == Y_AXIS ? getPreferredSpan(Y_AXIS) : super.getMinimumSpan(axis);
        }

        @Override
        public float getMaximumSpan(int axis) {
            // Sin tope vertical, el bloque se estiraría hasta ocupar el alto libre de la vista.
            return axis == Y_AXIS ? getPreferredSpan(Y_AXIS) : super.getMaximumSpan(axis);
        }

        /** Texto del bloque sin el salto final que añade el parser. */
        private static String codeText(Element pre) {
            try {
                String text = pre.getDocument().getText(pre.getStartOffset(), pre.getEndOffset() - pre.getStartOffset());
                return text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
            } catch (BadLocationException e) {
                return "";
            }
        }
    }

    /**
     * Línea horizontal (---). Swing la pinta con su propio color, que no sale de la paleta; esta usa RULE.
     */
    private static final class RuleView extends View {

        /** Espacio sobre y bajo la línea, en píxeles. */
        private static final int SPACE = 10;

        private final Color color;

        RuleView(Element elem, Color color) {
            super(elem);
            this.color = color;
        }

        @Override
        public float getPreferredSpan(int axis) {
            return axis == Y_AXIS ? 2 * SPACE + 1 : 0f;
        }

        @Override
        public float getMinimumSpan(int axis) {
            return getPreferredSpan(axis);
        }

        @Override
        public float getMaximumSpan(int axis) {
            // Sin tope horizontal, la línea ocupa todo el ancho de la vista.
            return axis == X_AXIS ? Integer.MAX_VALUE : getPreferredSpan(axis);
        }

        @Override
        public void paint(Graphics g, Shape allocation) {
            Rectangle r = allocation.getBounds();
            g.setColor(color);
            g.fillRect(r.x, r.y + SPACE, r.width, 1);
        }

        @Override
        public Shape modelToView(int pos, Shape a, Position.Bias b) {
            return a;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            bias[0] = Position.Bias.Forward;
            return getStartOffset();
        }
    }

    /**
     * Casilla de una tarea, pintada con {@code Graphics2D}. El texto «[ ]» o «[x]» sigue en el documento, así que
     * el enlace task:N y el clic no cambian. Sin marcar es un cuadro vacío; marcada, lleva además una marca de verificación.
     */
    private static final class TaskBoxView extends View {

        private static final int BOX = 12;
        private static final int GAP = 6;

        private final Color color;
        private final boolean checked;

        TaskBoxView(Element elem, Color color, boolean checked) {
            super(elem);
            this.color = color;
            this.checked = checked;
        }

        @Override
        public float getPreferredSpan(int axis) {
            return axis == X_AXIS ? BOX + GAP : BOX + 2;
        }

        @Override
        public float getMinimumSpan(int axis) {
            return getPreferredSpan(axis);
        }

        @Override
        public float getMaximumSpan(int axis) {
            return getPreferredSpan(axis);
        }

        @Override
        public void paint(Graphics g, Shape allocation) {
            Rectangle r = allocation.getBounds();
            float x = r.x + 1f;
            float y = r.y + (r.height - BOX) / 2f;
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(new RoundRectangle2D.Float(x, y, BOX - 1, BOX - 1, 3, 3));
                if (checked) {
                    Path2D.Float mark = new Path2D.Float();
                    mark.moveTo(x + 2.5f, y + BOX / 2f);
                    mark.lineTo(x + BOX * 0.42f, y + BOX - 3f);
                    mark.lineTo(x + BOX - 2.5f, y + 3f);
                    g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(mark);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Shape modelToView(int pos, Shape a, Position.Bias b) {
            return a;
        }

        @Override
        public int viewToModel(float x, float y, Shape a, Position.Bias[] bias) {
            bias[0] = Position.Bias.Forward;
            return getStartOffset();
        }
    }
}
