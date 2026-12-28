package codebench.ui;

import codebench.engine.CompileDiagnostics;
import codebench.engine.OnliCodeLang;
import codebench.engine.OnliCodeRunner;
import codebench.i18n.Texts;
import codebench.notes.NotesStore;
import codebench.storage.AppLog;
import codebench.storage.OnliCodeState;
import codebench.storage.TextFiles;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Modo OnliCode: explorador de archivos, editor, notas y consola de un proyecto. */
public final class OnliCodeWindow extends JFrame {

    private static final int WINDOW_WIDTH = 1100;
    private static final int WINDOW_HEIGHT = 700;
    private static final int MIN_WIDTH = 780;
    private static final int MIN_HEIGHT = 500;
    private static final int SAVE_DELAY_MS = 700;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    /** Un doble clic en Ejecutar no debe iniciar y detener: el segundo clic se ignora. */
    static final long DOUBLE_CLICK_GUARD_MS = 400L;
    /** Cuánto se ve «Guardado» tras guardar. */
    private static final int SAVED_MESSAGE_MS = 2000;

    private final OnliCodeState state;
    private final Path projectPath;
    private final CodeEditor codeEditor = new CodeEditor("");
    private final ConsoleView console = new ConsoleView(Texts.get("onlicode.consoleEmpty"));
    private final RunIndicator runIndicator = new RunIndicator(Texts.get("status.ready"));
    private final FileExplorer explorer = new FileExplorer();
    /** Se construye la primera vez que se muestra Notas; hasta entonces es null. */
    private NotesPanel notesPanel;
    private final NotesStore notesStore;
    private final Timer codeSaveTimer;

    private final RailButton explorerButton = new RailButton(RailButton.Glyph.FOLDER, Texts.get("onlicode.explorer"));
    private final RailButton notesButton = new RailButton(RailButton.Glyph.NOTE, Texts.get("onlicode.notes"));
    private final RailButton consoleButton = new RailButton(RailButton.Glyph.CONSOLE, Texts.get("onlicode.console"));
    private final ActionButton runButton = new ActionButton(Texts.get("onlicode.run"), ActionButton.Style.PRIMARY);
    private final ActionButton clearButton = new ActionButton(Texts.get("onlicode.clear"), ActionButton.Style.GHOST);

    private Path activeFile;
    /** Último archivo abierto, de código o de notas: el que se recuerda al cerrar. */
    private Path lastActive;
    /** Hay texto del editor sin guardar. Un archivo que solo se ha abierto no se vuelve a escribir. */
    private boolean fileDirty;
    private boolean loading;
    /** Ejecución en curso, o null. También la leen los hilos que entregan la salida. */
    private volatile OnliCodeRunner activeRun;
    private boolean stopping;
    private boolean goHome;

    private final JLabel tabFile = label("", Theme.UI_SMALL, Theme.TEXT);
    private final JLabel modifiedDot = label("", Theme.UI_SMALL, Theme.ACCENT);
    private final JLabel statusLang = label("", Theme.UI_SMALL, Theme.TEXT_MUTED);
    private final JLabel statusSave = label("", Theme.UI_SMALL, Theme.TEXT_MUTED);
    private final JLabel statusPos = label("Ln 1, Col 1", Theme.UI_SMALL, Theme.TEXT_MUTED);
    private final SaveIndicator saveIndicator = new SaveIndicator(statusSave, SAVED_MESSAGE_MS);

    private PanelDock dock;

    public OnliCodeWindow(OnliCodeState state, Path projectPath) {
        super(Texts.get("onlicode.title") + " — " + projectPath.getFileName());
        this.state = state;
        this.projectPath = projectPath;
        this.notesStore = new NotesStore(projectPath);
        setUndecorated(true);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        codeSaveTimer = new Timer(SAVE_DELAY_MS, e -> saveActiveFile());
        codeSaveTimer.setRepeats(false);

        explorer.setShowGenerated(panelPrefs().isShowGenerated());
        explorer.setShowGeneratedListener(shown -> {
            panelPrefs().setShowGenerated(shown);
            if (state != null) {
                state.save();
            }
        });
        explorer.setRoot(projectPath);
        explorer.setFileOpenListener(this::openFile);
        explorer.setFileChangeListener(new FileExplorer.FileChangeListener() {
            @Override
            public void renamed(Path from, Path to) {
                followRename(from, to);
            }

            @Override
            public void deleted(Path path) {
                if (activeFile != null && activeFile.startsWith(path)) {
                    closeFile();
                }
            }

            @Override
            public void failed(String message) {
                Toast.show(OnliCodeWindow.this, StateIcon.ERROR, message);
            }
        });

        JComponent explorerPanel = buildLeftPanel();

        Card editorCard = new Card();
        JPanel editorBody = new JPanel(new BorderLayout(0, 0));
        editorBody.setOpaque(false);
        editorBody.add(buildEditorTabBar(), BorderLayout.NORTH);
        editorBody.add(codeEditor, BorderLayout.CENTER);
        editorCard.setBody(editorBody);

        OnliCodeState.PanelPrefs prefs = panelPrefs();
        dock = new PanelDock(explorerPanel, editorCard, this::buildNotesPanel, buildConsole(),
                prefs.isExplorerVisible(), prefs.isNotesVisible(), prefs.isConsoleVisible());
        dock.setOnChange(this::syncRail);

        SideRail rail = new SideRail();
        RailButton homeButton = new RailButton(RailButton.Glyph.HOME, Texts.get("onlicode.home"));
        homeButton.addActionListener(e -> close(true));
        explorerButton.addActionListener(e -> dock.toggle(PanelDock.Panel.EXPLORER));
        notesButton.addActionListener(e -> dock.toggle(PanelDock.Panel.NOTES));
        consoleButton.addActionListener(e -> dock.toggle(PanelDock.Panel.CONSOLE));
        explorerButton.setHint(PanelShortcuts.tooltip(Texts.get("onlicode.explorer"), PanelShortcuts.Binding.EXPLORER));
        notesButton.setHint(PanelShortcuts.tooltip(Texts.get("onlicode.notes"), PanelShortcuts.Binding.NOTES));
        consoleButton.setHint(PanelShortcuts.tooltip(Texts.get("onlicode.console"), PanelShortcuts.Binding.CONSOLE));
        rail.addTop(homeButton);
        rail.addTop(explorerButton);
        rail.addTop(notesButton);
        rail.addTop(consoleButton);
        syncRail();
        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Theme.BACKGROUND);
        body.add(rail, BorderLayout.WEST);
        body.add(dock.component(), BorderLayout.CENTER);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BACKGROUND);
        content.add(buildHeader(), BorderLayout.NORTH);
        content.add(body, BorderLayout.CENTER);
        content.add(buildStatusBar(), BorderLayout.SOUTH);

        setContentPane(content);
        installShortcuts();
        new FrameResizer(this, MIN_WIDTH, MIN_HEIGHT).install();

        codeEditor.addChangeListener(this::onCodeEdited);
        codeEditor.addCaretPositionListener((line, col) -> statusPos.setText("Ln " + line + ", Col " + col));
        console.setSourceOpener(this::openSource);
        console.setContentListener(() -> clearButton.setEnabled(!console.isEmpty()));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close(false);
            }
        });

        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        setLocationRelativeTo(null);
        restoreState();
    }

    public boolean isGoHome() {
        return goHome;
    }

    /** Guarda, detiene lo que esté en marcha y cierra. Si no se puede guardar, pregunta antes de perder el texto. */
    private void close(boolean home) {
        // Notas que nunca se mostraron no tienen nada que guardar ni crean notes.md.
        boolean saved = saveActiveFile() & (notesPanel == null || notesPanel.save());
        if (!saved && !Prompt.confirm(this, Texts.get("onlicode.closeUnsavedTitle"),
                Texts.get("onlicode.closeUnsaved"), Texts.get("onlicode.closeAnyway"))) {
            return;
        }
        goHome = home;
        codeSaveTimer.stop();
        if (notesPanel != null) {
            notesPanel.stopAutosave();
        }
        saveState();
        stopRun();
        dispose();
    }

    /** Paneles de este proyecto: los guardados, o los iniciales (solo Explorador y Editor) si no hay estado. */
    private OnliCodeState.PanelPrefs panelPrefs() {
        return (state == null ? OnliCodeState.inMemory() : state).getPanelPrefs(projectPath.toString());
    }

    private void syncRail() {
        explorerButton.setActive(dock.isVisible(PanelDock.Panel.EXPLORER));
        notesButton.setActive(dock.isVisible(PanelDock.Panel.NOTES));
        consoleButton.setActive(dock.isVisible(PanelDock.Panel.CONSOLE));
    }

    /** Construye las Notas la primera vez que se muestran. Hasta entonces el proyecto no paga su coste. */
    private JComponent buildNotesPanel() {
        notesPanel = new NotesPanel(projectPath, state, this, explorer::refresh);
        notesPanel.load();
        return notesPanel;
    }

    private void saveState() {
        if (state != null) {
            state.setLastProjectPath(projectPath.toString());
            state.setActiveFile(lastActive != null ? lastActive.toString() : "");
            state.setCursorPosition(0);
            state.setLastMode("onlicode");
            OnliCodeState.PanelPrefs prefs = panelPrefs();
            prefs.setExplorerVisible(dock.isVisible(PanelDock.Panel.EXPLORER));
            prefs.setNotesVisible(dock.isVisible(PanelDock.Panel.NOTES));
            prefs.setConsoleVisible(dock.isVisible(PanelDock.Panel.CONSOLE));
            state.addRecentProject(projectPath.getFileName().toString(), projectPath.toString());
            state.save();
        }
    }

    private void restoreState() {
        closeFile();
        // El último archivo guardado puede ser de otro proyecto: en ese caso se abre el Main de este.
        Path saved = state == null || state.getActiveFile() == null || state.getActiveFile().isEmpty()
                ? null : Paths.get(state.getActiveFile());
        Path defaultMain = projectPath.resolve("Main.java");
        if (saved != null && absolute(saved).startsWith(absolute(projectPath)) && Files.isRegularFile(saved)) {
            if (notesStore.isNote(saved)) {
                // La última vez se estaba en una nota: el editor de código carga Main.java; el panel abre su nota principal.
                lastActive = saved;
                if (Files.isRegularFile(defaultMain)) {
                    openFile(defaultMain);
                }
            } else {
                openFile(saved);
            }
        } else if (Files.isRegularFile(defaultMain)) {
            openFile(defaultMain);
        }
    }

    private static Path absolute(Path path) {
        return path.toAbsolutePath().normalize();
    }

    // ── Archivo abierto ─────────────────────────────────────────────

    private void openFile(Path file) {
        if (notesStore.isNote(file)) {
            openNote(file);
            return;
        }
        if (file.equals(activeFile)) {
            lastActive = file;
            codeEditor.focusText();
            return;
        }
        if (!saveActiveFile()) {
            Toast.show(this, StateIcon.ERROR, Texts.format("onlicode.saveFailed", name(activeFile)));
            return;
        }
        String content;
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                Toast.show(this, StateIcon.WARNING, Texts.format("onlicode.fileTooBig", name(file)));
                return;
            }
            content = TextFiles.readText(file);
        } catch (CharacterCodingException e) {
            Toast.show(this, StateIcon.WARNING, Texts.format("onlicode.notText", name(file)));
            return;
        } catch (IOException e) {
            AppLog.error("No se pudo abrir " + file, e);
            Toast.show(this, StateIcon.ERROR, Texts.format("onlicode.openFailed", name(file)));
            return;
        }
        showFile(file, content);
        lastActive = file;
        codeEditor.focusText();
    }

    /**
     * Una nota (notes.md o notes/*.md) abierta desde el explorador va al panel de Notas: se muestra si estaba oculta y
     * se activa su pestaña. El archivo de código abierto no se toca.
     */
    private void openNote(Path file) {
        dock.setVisible(PanelDock.Panel.NOTES, true);
        notesPanel.showNote(file);
        lastActive = file;
    }

    private void closeFile() {
        showFile(null, "");
    }

    private void showFile(Path file, String content) {
        codeSaveTimer.stop();
        activeFile = file;
        loading = true;
        try {
            codeEditor.setText(content);
        } finally {
            loading = false;
        }
        codeEditor.setEditable(file != null, file == null ? Texts.get("onlicode.noFile") : "");
        fileDirty = false;
        saveIndicator.reset();
        modifiedDot.setText("");
        updateFileInfo();
    }

    private void updateFileInfo() {
        OnliCodeLang lang = activeFile == null ? null : OnliCodeLang.fromFileName(name(activeFile));
        tabFile.setText(activeFile == null ? "" : name(activeFile));
        statusLang.setText(activeFile == null ? "" : lang != null ? lang.getLabel() : Texts.get("onlicode.plainText"));
        updateRunButton();
    }

    private void followRename(Path from, Path to) {
        if (activeFile != null && activeFile.startsWith(from)) {
            activeFile = activeFile.equals(from) ? to : to.resolve(from.relativize(activeFile));
            updateFileInfo();
        }
    }

    private void onCodeEdited() {
        if (loading || activeFile == null) {
            return;
        }
        if (!fileDirty) {
            fileDirty = true;
            modifiedDot.setText("●");
            saveIndicator.edited();
        }
        codeSaveTimer.restart();
    }

    /** Guarda el archivo si se ha editado. Devuelve false si no se pudo: el texto sigue en el editor. */
    private boolean saveActiveFile() {
        codeSaveTimer.stop();
        if (activeFile == null || !fileDirty) {
            return true;
        }
        try {
            Files.write(activeFile, codeEditor.getText().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            AppLog.error("No se pudo guardar " + activeFile, e);
            saveIndicator.failed();
            return false;
        }
        fileDirty = false;
        modifiedDot.setText("");
        saveIndicator.saved();
        return true;
    }

    private static String name(Path file) {
        return file.getFileName().toString();
    }

    // ── Ejecución ───────────────────────────────────────────────────

    private void updateRunButton() {
        boolean running = activeRun != null;
        OnliCodeLang lang = activeFile == null ? null : OnliCodeLang.fromFileName(name(activeFile));
        runButton.setStyle(running ? ActionButton.Style.STOP : ActionButton.Style.PRIMARY);
        runButton.setText(Texts.get(stopping ? "status.stopping" : running ? "onlicode.stop" : "onlicode.run"));
        runButton.setEnabled(running ? !stopping : lang != null);
        runButton.setToolTipText(Texts.get(running ? "tooltip.stop" : activeFile == null ? "onlicode.noFile"
                : lang == null ? "onlicode.cannotRun" : "onlicode.runTooltip"));
    }

    private void runCode() {
        OnliCodeLang lang = activeFile == null ? null : OnliCodeLang.fromFileName(name(activeFile));
        if (activeRun != null || lang == null) {
            return;
        }
        if (!saveActiveFile()) {
            Toast.show(this, StateIcon.ERROR, Texts.format("onlicode.saveFailed", name(activeFile)));
            return;
        }
        dock.setVisible(PanelDock.Panel.CONSOLE, true);
        Path file = activeFile;
        OnliCodeRunner runner = new OnliCodeRunner();
        activeRun = runner;
        stopping = false;
        updateRunButton();
        codeEditor.setDiagnostics(null);
        console.clear();
        console.line(ConsoleView.Kind.INFO, Texts.format("onlicode.runStart", name(file)));
        runIndicator.start(Texts.get("status.running"));

        new SwingWorker<OnliCodeRunner.Outcome, OnliCodeRunner.Phase>() {
            private volatile boolean anyOutput;

            @Override
            protected OnliCodeRunner.Outcome doInBackground() {
                return runner.run(lang, file, new OnliCodeRunner.Listener() {
                    @Override
                    public void phase(OnliCodeRunner.Phase phase) {
                        publish(phase);
                    }

                    @Override
                    public void output(boolean error, String text) {
                        // Un proceso hijo puede seguir escribiendo: su texto no debe caer en la ejecución siguiente.
                        if (activeRun == runner) {
                            anyOutput = true;
                            console.append(error ? ConsoleView.Kind.ERR : ConsoleView.Kind.OUT, text);
                        }
                    }
                });
            }

            @Override
            protected void process(List<OnliCodeRunner.Phase> phases) {
                if (activeRun == runner && !stopping) {
                    runIndicator.progress(Texts.get(phases.get(phases.size() - 1) == OnliCodeRunner.Phase.COMPILING
                            ? "status.compilingOnly" : "status.running"));
                }
            }

            @Override
            protected void done() {
                activeRun = null;
                stopping = false;
                updateRunButton();
                try {
                    showOutcome(get(), lang, file, anyOutput);
                } catch (Exception e) {
                    AppLog.error("Fallo al ejecutar " + file, e);
                    finishRun(StateIcon.ERROR, ConsoleView.Kind.ERROR, Texts.get("status.internalError"));
                }
                explorer.refresh();
            }
        }.execute();
    }

    private void showOutcome(OnliCodeRunner.Outcome outcome, OnliCodeLang lang, Path file, boolean anyOutput) {
        String millis = String.valueOf(outcome.getMillis());
        switch (outcome.getStatus()) {
            case OK:
                if (!anyOutput) {
                    console.line(ConsoleView.Kind.INFO, Texts.get("console.noOutput"));
                }
                finishRun(StateIcon.OK, ConsoleView.Kind.OK, Texts.format("onlicode.finished", millis));
                break;
            case COMPILE_ERROR:
                console.append(ConsoleView.Kind.ERR, outcome.getMessage());
                if (file.equals(activeFile) && !fileDirty) {
                    codeEditor.setDiagnostics(CompileDiagnostics.errorsFor(outcome.getMessage(), name(file)));
                }
                finishRun(StateIcon.ERROR, ConsoleView.Kind.ERROR, Texts.get("onlicode.compileError"));
                break;
            case RUNTIME_ERROR:
                finishRun(StateIcon.ERROR, ConsoleView.Kind.ERROR,
                        Texts.format("onlicode.runtimeError", String.valueOf(outcome.getExitCode())));
                break;
            case TIMEOUT:
                console.closingLine(ConsoleView.Kind.WARNING, Texts.format("onlicode.timeout",
                        String.valueOf(OnliCodeRunner.RUN_TIMEOUT_MS / 1000)));
                runIndicator.finish(StateIcon.WARNING, Texts.get("status.timeout"));
                break;
            case STOPPED:
                finishRun(StateIcon.WARNING, ConsoleView.Kind.WARNING, Texts.get("status.stopped"));
                break;
            case NO_RUNTIME:
                console.line(ConsoleView.Kind.ERROR, Texts.format("onlicode.runtimeNotFound", lang.getLabel()));
                runIndicator.finish(StateIcon.ERROR, Texts.get("onlicode.runtimeMissing"));
                break;
            default:
                console.line(ConsoleView.Kind.ERR, outcome.getMessage());
                finishRun(StateIcon.ERROR, ConsoleView.Kind.ERROR, Texts.get("status.internalError"));
                break;
        }
    }

    private void finishRun(StateIcon icon, ConsoleView.Kind kind, String text) {
        console.closingLine(kind, text);
        runIndicator.finish(icon, text);
    }

    /** Pide parar. El botón vuelve a Ejecutar cuando el proceso ha terminado de verdad. */
    private void stopRun() {
        OnliCodeRunner runner = activeRun;
        if (runner == null || stopping) {
            return;
        }
        stopping = true;
        updateRunButton();
        runIndicator.progress(Texts.get("status.stopping"));
        // Cerrar procesos puede tardar: fuera del hilo de eventos. No es daemon para que termine al cerrar.
        new Thread(runner::stop, "onlicode-stop").start();
    }

    private void openSource(String fileName, int line) {
        Path folder = activeFile == null ? projectPath : activeFile.getParent();
        Path target = folder.resolve(fileName);
        if (activeFile != null && absolute(target).equals(absolute(activeFile))) {
            codeEditor.goToLine(line);
        } else if (Files.isRegularFile(target) && absolute(target).startsWith(absolute(projectPath))) {
            openFile(target);
            if (target.equals(activeFile)) {
                codeEditor.goToLine(line);
            }
        } else {
            Toast.show(this, StateIcon.IDLE, Texts.format("console.notInProject", fileName));
        }
    }

    private JPanel buildHeader() {
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(new WindowControl(WindowControl.Kind.MINIMIZE, () -> setState(ICONIFIED)));
        controls.add(new WindowControl(WindowControl.Kind.MAXIMIZE, this::toggleMaximize));
        controls.add(new WindowControl(WindowControl.Kind.CLOSE, () -> close(false)));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        brand.setOpaque(false);
        brand.add(new BrandMark());
        JLabel appName = label(Texts.get("onlicode.title"), Theme.BRAND_FONT, Theme.TEXT);
        brand.add(appName);
        brand.add(label(" / ", Theme.UI_SMALL, Theme.DISABLED_TEXT));
        JLabel projName = label(projectPath.getFileName().toString(), Theme.UI_SMALL, Theme.TEXT_MUTED);
        brand.add(projName);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        left.setOpaque(false);
        left.add(brand);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(3, 8, 3, 0)));
        header.add(Dialogs.centered(left), BorderLayout.WEST);
        header.add(controls, BorderLayout.EAST);
        installDragging(header);
        return header;
    }

    private JPanel buildEditorTabBar() {
        JPanel tab = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        tab.setOpaque(true);
        tab.setBackground(Theme.SURFACE);
        tab.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));

        tab.add(label("<>", Theme.MONO, Theme.TEXT_MUTED));
        tab.add(tabFile);
        modifiedDot.setToolTipText(Texts.get("onlicode.unsaved"));
        tab.add(modifiedDot);

        runButton.reserveWidth(Texts.get("onlicode.run"), Texts.get("onlicode.stop"), Texts.get("status.stopping"));
        runButton.setMultiClickThreshhold(DOUBLE_CLICK_GUARD_MS);
        runButton.addActionListener(e -> {
            if (activeRun != null) {
                stopRun();
            } else {
                runCode();
            }
        });

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        right.setOpaque(false);
        right.add(runButton);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(true);
        bar.setBackground(Theme.SURFACE);
        bar.add(tab, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    /** El árbol del proyecto, sin rótulo: su nodo raíz ya nombra el proyecto y el botón del rail nombra el panel. */
    private JComponent buildLeftPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.OUTLINE));
        panel.add(explorer, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(240, 0));
        return panel;
    }

    /** Cabecera de la Consola (rótulo, indicador de ejecución y Limpiar) sobre su vista. */
    private JComponent buildConsole() {
        JLabel consoleLabel = label(Texts.get("onlicode.console"), Theme.UI_HEADER, Theme.TEXT);
        consoleLabel.setOpaque(true);
        consoleLabel.setBackground(Theme.SURFACE_HIGH);
        consoleLabel.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));

        clearButton.setToolTipText(Texts.get("tooltip.clearConsole"));
        clearButton.setEnabled(false);
        clearButton.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        clearButton.addActionListener(e -> console.clear());
        JPanel consoleHeader = new JPanel(new BorderLayout(8, 0));
        consoleHeader.setBackground(Theme.BACKGROUND);
        consoleHeader.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        consoleHeader.add(consoleLabel, BorderLayout.WEST);
        consoleHeader.add(runIndicator, BorderLayout.CENTER);
        consoleHeader.add(clearButton, BorderLayout.EAST);
        JPanel consoleBody = new JPanel(new BorderLayout());
        consoleBody.setOpaque(false);
        consoleBody.add(consoleHeader, BorderLayout.NORTH);
        consoleBody.add(console, BorderLayout.CENTER);
        return consoleBody;
    }

    private JPanel buildStatusBar() {
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(statusLang);
        left.add(statusSave);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(statusPos);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private void installShortcuts() {
        shortcut("control ENTER", this::runCode);
        shortcut("control F2", this::stopRun);
        shortcut("control S", this::saveActiveFile);
        shortcut("control L", console::clear);
        shortcut("control F", () -> {
            if (activeFile != null) {
                codeEditor.showSearch();
            }
        });
        shortcut("F1", () -> HelpDialog.show(this));
        PanelShortcuts.install(getRootPane(), dock);
    }

    private void shortcut(String key, Runnable action) {
        Dialogs.onKey(getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, key, action);
    }

    private void toggleMaximize() {
        if ((getExtendedState() & MAXIMIZED_BOTH) != 0) {
            setExtendedState(NORMAL);
        } else {
            setExtendedState(MAXIMIZED_BOTH);
        }
    }

    private void installDragging(JPanel target) {
        MouseAdapter drag = new MouseAdapter() {
            private int offsetX, offsetY;

            @Override
            public void mousePressed(MouseEvent e) {
                Point screen = e.getLocationOnScreen();
                Point loc = getLocation();
                offsetX = screen.x - loc.x;
                offsetY = screen.y - loc.y;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if ((getExtendedState() & MAXIMIZED_BOTH) != 0) {
                    return;
                }
                Point screen = e.getLocationOnScreen();
                setLocation(screen.x - offsetX, screen.y - offsetY);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    toggleMaximize();
                }
            }
        };
        target.addMouseListener(drag);
        target.addMouseMotionListener(drag);
    }

    private static JLabel label(String text, Font font, Color fg) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(fg);
        return l;
    }

}
