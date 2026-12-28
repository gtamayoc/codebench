package codebench.ui;

import codebench.i18n.Texts;
import codebench.engine.ExecutionMetrics;
import codebench.engine.ExecutionResult;
import codebench.engine.CaseGenerator;
import codebench.engine.CodeRunner;
import codebench.engine.CompileDiagnostics;
import codebench.engine.Environment;
import codebench.engine.JdkLocator;
import codebench.engine.Language;
import codebench.engine.Toolchain;
import codebench.engine.TestCase;
import codebench.engine.TestResult;
import codebench.engine.TestRunReport;
import codebench.engine.TestRunner;
import codebench.engine.VersionComparator;
import codebench.storage.AppLog;
import codebench.storage.Config;
import codebench.storage.History;
import codebench.storage.Session;
import codebench.storage.SessionStore;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.KeyStroke;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.JFileChooser;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class MainWindow extends JFrame {

    private static final int WINDOW_WIDTH = 1140;
    private static final int WINDOW_HEIGHT = 720;
    private static final int MIN_WIDTH = 820;
    private static final int MIN_HEIGHT = 540;
    private static final int SIDE_WIDTH = 340;
    private static final int LEFT_PANEL_WIDTH = 300;
    private static final int GAP = 4;

    static final String MAIN_CLASS = "Solution";
    private static final int SAVE_DELAY_MS = 700;
    private static final String LEFT_TESTS = "tests";
    private static final String LEFT_VERSIONS = "versions";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final SessionStore store;
    /** Se abre en segundo plano: la ventana no espera a la base de datos. */
    private final CompletableFuture<History> history;
    /** Escribe el historial en orden y fuera del hilo de eventos. Su hilo termina solo al quedar sin trabajo. */
    private static final ExecutorService HISTORY_WRITER = historyWriter();
    private Session session;
    private final Timer saveTimer = new Timer(SAVE_DELAY_MS, e -> saveNow());
    private final JLabel problemLabel = label(Texts.get("label.problem"), Theme.UI_FONT, Theme.TEXT);
    private final JComboBox<Language> languageBox = new JComboBox<>(Language.values());
    private final JComboBox<Toolchain> jdkBox = new JComboBox<>();
    private final Config config = new Config(Paths.get("workspace"));
    private List<Toolchain> toolchains = new ArrayList<>();
    private boolean controlsUpdating;

    private int sideWidth = SIDE_WIDTH;
    private final CardLayout sideCards = new CardLayout();
    private final JPanel sideBody = new JPanel(sideCards);
    private final JPanel rightDock = new JPanel(new BorderLayout());
    private final RunIndicator runIndicator = new RunIndicator(Texts.get("status.ready"));
    private String activeSideTab;
    /** true mientras el divisor lateral no se ha podido colocar porque el contenedor aún no tiene altura. */
    private boolean sideDividerPending = true;
    private JSplitPane hsplit;
    private JSplitPane outerSplit;
    private JPanel leftPanel;
    private boolean leftPanelVisible = true;
    private int leftPanelWidth = LEFT_PANEL_WIDTH;
    private final CardLayout leftCards = new CardLayout();
    private final JPanel leftBody = new JPanel(leftCards);
    private final JLabel leftTitle = label("", Theme.UI_HEADER, Theme.TEXT);
    private String activeLeftTab = LEFT_TESTS;

    private final CodeEditor codeEditor = new CodeEditor("");
    private final ConsoleView results = new ConsoleView(Texts.get("results.empty"));
    private final ConsoleView console = new ConsoleView(Texts.get("console.empty"));
    private final JLabel statusLabel = label(Texts.get("status.ready"), Theme.UI_SMALL, Theme.TEXT_MUTED);
    private final ActionButton runButton = new ActionButton(Texts.get("action.run"), ActionButton.Style.PRIMARY);
    private final ActionButton runAllButton = new ActionButton(Texts.get("action.runAll"), ActionButton.Style.GHOST);
    private final TestCasesPanel testsPanel = new TestCasesPanel();
    private final ProblemPanel problemPanel = new ProblemPanel();
    private final JLabel sourceFileLabel = label("Solution.java", Theme.UI_SMALL, Theme.TEXT);
    private final javax.swing.JComboBox<String> exampleBox = new javax.swing.JComboBox<>();
    private final List<String> exampleIds = new ArrayList<>();
    private ActionButton exampleRun;
    private JMenuItem openOriginal;
    private JMenuItem mainAction;
    private final MetricsPanel metricsPanel = new MetricsPanel();
    private final CodeRunner runner = CodeRunner.defaultRunner();
    private final TestRunner testRunner = TestRunner.defaultRunner();

    private final ActionButton compareButton = new ActionButton(Texts.get("action.compare"), ActionButton.Style.GHOST);
    private final ActionButton sessionsButton = new ActionButton(Texts.get("action.sessions"), ActionButton.Style.GHOST);
    private final ActionButton loadButton = new ActionButton(Texts.get("action.loadVersion"), ActionButton.Style.GHOST);
    private final DefaultListModel<Session.Version> versionsModel = new DefaultListModel<>();
    private final ChoiceList<Session.Version> versionsList = new ChoiceList<>(versionsModel,
            Texts.get("versions.empty"), Session.Version::getName, v -> formatDate(v.getSavedAt()),
            this::loadSelectedVersion);

    private ToggleChip performanceToggle;
    private ToggleChip resultsToggle;
    private ToggleChip consoleToggle;
    /** Trabajo en curso (ejecutar, probar o generar), o null. */
    private StoppableWorker<?, ?> activeRun;

    private EditorFooter editorFooter;
    private JLabel modifiedDot;
    private JLabel testCaseBadge;
    private JPanel testResultBanner;
    private JLabel bannerIcon;
    private JLabel bannerLabel;
    private ActivityRail activityRail;

    private Runnable homeAction;

    public void setHomeAction(Runnable action) {
        this.homeAction = action;
    }

    private static ExecutorService historyWriter() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 2, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> new Thread(task, "history-writer"));
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public MainWindow(SessionStore store, CompletableFuture<History> history, Session session) {
        super(Texts.get("app.title"));
        this.store = store;
        this.history = history;
        setUndecorated(true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        saveTimer.setRepeats(false);

        // ── Editor card (center column) ───────────────────────────────
        Card editorCard = new Card();
        JPanel editorBody = new JPanel(new BorderLayout(0, 0));
        editorBody.setOpaque(false);
        editorBody.add(buildEditorTabBar(), BorderLayout.NORTH);
        editorBody.add(codeEditor, BorderLayout.CENTER);
        editorCard.setBody(editorBody);

        // ── Left panel (test cases column) ────────────────────────────
        leftPanel = buildLeftPanel();

        // ── Right dock (results / console / performance) ──────────────
        results.setSourceOpener(this::openSource);
        console.setSourceOpener(this::openSource);

        testResultBanner = new JPanel(new BorderLayout(8, 0));
        testResultBanner.setVisible(false);
        testResultBanner.setBackground(Theme.SUCCESS_FILL);
        testResultBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)));
        bannerIcon = label("", Theme.BRAND_FONT, Theme.TEXT);
        bannerLabel = label("", Theme.UI_SMALL, Theme.SUCCESS);
        testResultBanner.add(bannerIcon, BorderLayout.WEST);
        testResultBanner.add(bannerLabel, BorderLayout.CENTER);

        JPanel resultsBody = new JPanel(new BorderLayout());
        resultsBody.setOpaque(false);
        resultsBody.add(testResultBanner, BorderLayout.NORTH);
        resultsBody.add(testsPanel, BorderLayout.CENTER);
        testsPanel.setGenerateAction(this::openGenerator);

        sideBody.setOpaque(false);
        sideBody.add(resultsBody, "results");
        sideBody.add(console, "console");
        sideBody.add(metricsPanel, "performance");

        // Una sola cabecera para los tres paneles: el estado de la ejecución se ve en cualquiera de ellos.
        JPanel sideHeader = new JPanel(new BorderLayout(8, 0));
        sideHeader.setBackground(Theme.SURFACE);
        sideHeader.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(4, 4, 4, 8)));
        sideHeader.add(buildOutputTabs(), BorderLayout.WEST);
        sideHeader.add(runIndicator, BorderLayout.CENTER);

        rightDock.setBackground(Theme.SURFACE);
        rightDock.setPreferredSize(new Dimension(sideWidth, 0));
        rightDock.setVisible(false);
        rightDock.add(sideHeader, BorderLayout.NORTH);
        rightDock.add(sideBody, BorderLayout.CENTER);

        // ── Split panes: left | (editor | right) ─────────────────────
        rightDock.setMinimumSize(new Dimension(260, sideHeader.getPreferredSize().height));
        editorCard.setPreferredSize(new Dimension(360, 200));
        editorCard.setMinimumSize(new Dimension(300, 100));
        hsplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editorCard, rightDock);
        hsplit.setBorder(BorderFactory.createEmptyBorder());
        hsplit.setBackground(Theme.BACKGROUND);
        hsplit.setDividerSize(0);
        hsplit.setContinuousLayout(true);
        hsplit.setOneTouchExpandable(false);
        hsplit.setResizeWeight(1.0);
        // La construcción llama a placeDivider antes de que exista altura; se aplica al primer tamaño válido.
        hsplit.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (sideDividerPending && hsplit.getHeight() > 0) {
                    placeDivider();
                }
            }
        });

        leftPanel.setPreferredSize(new Dimension(LEFT_PANEL_WIDTH, 0));
        leftPanel.setMinimumSize(new Dimension(200, 0));
        outerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, hsplit);
        outerSplit.setBorder(BorderFactory.createEmptyBorder());
        outerSplit.setBackground(Theme.BACKGROUND);
        outerSplit.setDividerSize(4);
        // Junto al editor: arrastra un contorno y reajusta el texto una sola vez al soltar (tasks/ui-ux-linea-base.md).
        outerSplit.setContinuousLayout(false);
        outerSplit.setOneTouchExpandable(false);
        outerSplit.setResizeWeight(0.0);

        // ── Activity rail (far left icon bar) ─────────────────────────
        activityRail = new ActivityRail(Texts.get("leet.problem"), false);
        activityRail.addExplorerListener(e -> toggleLeftTab(LEFT_TESTS));
        activityRail.addSearchListener(e -> codeEditor.toggleSearch());
        activityRail.addGitListener(e -> toggleLeftTab(LEFT_VERSIONS));
        codeEditor.setSearchVisibilityListener(() -> activityRail.setSearchActive(codeEditor.isSearchVisible()));
        activityRail.addSettingsListener(e -> openSettings());

        // ── Toolbar + splits + editor status bar ──────────────────────
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(Theme.BACKGROUND);
        workspace.add(buildToolbar(), BorderLayout.NORTH);
        workspace.add(outerSplit, BorderLayout.CENTER);
        editorFooter = new EditorFooter(codeEditor::goToFirstError);
        workspace.add(editorFooter, BorderLayout.SOUTH);

        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(Theme.BACKGROUND);
        body.add(activityRail, BorderLayout.WEST);
        body.add(workspace, BorderLayout.CENTER);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BACKGROUND);
        content.add(body, BorderLayout.CENTER);
        content.add(buildStatusBar(), BorderLayout.SOUTH);

        getContentPane().setBackground(Theme.BACKGROUND);
        add(buildHeader(), BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        installShortcuts();
        new FrameResizer(this, MIN_WIDTH, MIN_HEIGHT).install();

        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                adaptSideWidth();
            }
        });

        showLeftTab(LEFT_TESTS);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        setLocationRelativeTo(null);
        adaptSideWidth();

        codeEditor.addChangeListener(this::scheduleSave);
        codeEditor.addChangeListener(() -> updateModifiedDot(true));
        codeEditor.addChangeListener(this::resetEditorStatus);
        codeEditor.addCaretPositionListener(editorFooter::setCaret);
        testsPanel.addChangeListener(this::scheduleSave);
        testsPanel.addChangeListener(this::updateTestBadge);
        testsPanel.addChangeListener(this::refreshExamples);
        testsPanel.onSelection(() -> updateActions(false));
        testsPanel.setRepeatAction(this::runSelectedTest);
        problemPanel.onChange(() -> {
            testsPanel.setSignature(session.signature);
            problemLabel.setText(session.getName());
            refreshExamples();
            scheduleSave();
        });
        codeEditor.addChangeListener(testsPanel::staleResults);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onClose();
            }
        });
        reloadToolchains(null);
        loadSession(session);
        showSideTab("results");
    }

    // ══════════════════════════════════════════════════════════════════
    // Layout: Title bar
    // ══════════════════════════════════════════════════════════════════

    private JPanel buildHeader() {
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        controls.add(new WindowControl(WindowControl.Kind.MINIMIZE, this::minimize));
        controls.add(new WindowControl(WindowControl.Kind.MAXIMIZE, this::toggleMaximize));
        controls.add(new WindowControl(WindowControl.Kind.CLOSE, this::closeWindow));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        brand.setOpaque(false);
        brand.add(new BrandMark());
        brand.add(label("CodeBench / Leet", Theme.BRAND_FONT, Theme.TEXT));
        problemLabel.setFont(Theme.UI_SMALL);
        problemLabel.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 8));
        problemLabel.setMinimumSize(new Dimension(0, 0));
        sessionsButton.setToolTipText(Texts.get("tooltip.sessions"));
        sessionsButton.addActionListener(e -> switchSession());

        JPanel toolRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        toolRight.setOpaque(false);
        toolRight.add(sessionsButton);
        toolRight.add(controls);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(3, 8, 3, 0)));
        header.add(Dialogs.centered(brand), BorderLayout.WEST);
        header.add(problemLabel, BorderLayout.CENTER);
        header.add(toolRight, BorderLayout.EAST);
        installDragging(header);
        return header;
    }

    private JPanel buildToolbar() {
        runButton.setToolTipText(Texts.get("tooltip.run"));
        runButton.getAccessibleContext().setAccessibleDescription(Texts.get("a11y.run"));
        runButton.reserveWidth(Texts.get("leet.tryCase"), Texts.get("action.stop"), Texts.get("status.stopping"));
        runButton.setMultiClickThreshhold(OnliCodeWindow.DOUBLE_CLICK_GUARD_MS);
        runButton.addActionListener(e -> {
            if (activeRun != null) {
                stopRun();
            } else {
                runSelectedTest();
            }
        });
        runAllButton.setToolTipText(Texts.get("tooltip.runAll"));
        runAllButton.getAccessibleContext().setAccessibleDescription(Texts.get("tooltip.runAll"));
        runAllButton.getAccessibleContext().setAccessibleDescription(Texts.get("a11y.runAll"));
        runAllButton.addActionListener(e -> runAllTests());

        testCaseBadge = label("", Theme.UI_HEADER, Theme.TEXT_MUTED);
        testCaseBadge.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        JPanel runGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        runGroup.setOpaque(false);
        runGroup.add(runButton);
        runGroup.add(runAllButton);
        runGroup.add(testCaseBadge);

        ActionMenu more = new ActionMenu(Texts.get("leet.moreActions"));
        mainAction = more.addAction(Texts.get("leet.main"), null, this::runSolution);
        more.addAction(Texts.get("leet.copy"), null, () -> java.awt.Toolkit.getDefaultToolkit()
                .getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(codeEditor.getText()), null));
        more.addSeparator();
        more.addAction(Texts.get("action.help"), "F1", this::openHelp);

        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBackground(Theme.SURFACE);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE),
                BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        toolbar.add(Dialogs.centered(runGroup), BorderLayout.WEST);
        toolbar.add(more.button, BorderLayout.EAST);
        return toolbar;
    }

    // ══════════════════════════════════════════════════════════════════
    // Layout: Left panel (test cases)
    // ══════════════════════════════════════════════════════════════════

    private JPanel buildOutputTabs() {
        resultsToggle = sideToggle(Texts.get("panel.results"), "results");
        consoleToggle = sideToggle(Texts.get("panel.console"), "console");
        performanceToggle = sideToggle(Texts.get("panel.performance"), "performance");
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabs.setOpaque(false);
        tabs.add(resultsToggle);
        tabs.add(consoleToggle);
        tabs.add(performanceToggle);
        return tabs;
    }

    private JPanel buildLeftPanel() {
        leftTitle.setOpaque(true);
        leftTitle.setBackground(Theme.SURFACE_HIGH);
        leftTitle.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));

        JPanel tabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 1, 0));
        tabBar.setBackground(Theme.BACKGROUND);
        tabBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        tabBar.add(leftTitle);

        testsPanel.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.OUTLINE));
        panel.add(tabBar, BorderLayout.NORTH);
        // Los dos paneles se conservan: al volver siguen la selección, el desplazamiento y el filtro de cada uno.
        JPanel versions = new JPanel(new BorderLayout());
        versions.setOpaque(false);
        versions.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));
        versions.add(scroll(versionsList), BorderLayout.CENTER);
        ActionButton save = new ActionButton(Texts.get("action.saveVersion"), ActionButton.Style.GHOST);
        save.addActionListener(e -> saveVersion());
        loadButton.setToolTipText(Texts.get("tooltip.loadVersion"));
        loadButton.addActionListener(e -> loadSelectedVersion());
        versionsList.addListSelectionListener(e -> updateActions(false));
        compareButton.setToolTipText(Texts.get("tooltip.compare"));
        compareButton.addActionListener(e -> openComparison());
        JPanel versionActions = new JPanel(new java.awt.GridLayout(0, 1, 4, 4));
        versionActions.add(save);
        versionActions.add(loadButton);
        versionActions.add(compareButton);
        versions.add(versionActions, BorderLayout.SOUTH);
        leftBody.setOpaque(false);
        JPanel problemBody = new JPanel(new BorderLayout());
        problemBody.add(problemPanel, BorderLayout.CENTER);
        JPanel problemActions = new JPanel(new java.awt.GridLayout(0, 1, 4, 4));
        problemActions.add(exampleBox);
        exampleRun = new ActionButton(Texts.get("leet.tryExample"), ActionButton.Style.GHOST);
        exampleRun.addActionListener(e -> {
            int selected = exampleBox.getSelectedIndex();
            if (selected >= 0 && selected < exampleIds.size()) {
                testsPanel.selectCase(exampleIds.get(selected));
                runSelectedTest();
            }
        });
        problemActions.add(exampleRun);
        ActionMenu problemMenu = new ActionMenu(Texts.get("leet.problemActions"));
        openOriginal = problemMenu.addAction(Texts.get("leet.openOriginal"), null, this::openOriginalLink);
        problemMenu.addAction(Texts.get("leet.export"), null, this::exportProblem);
        problemActions.add(problemMenu.button);
        exampleBox.getAccessibleContext().setAccessibleName(Texts.get("leet.example"));
        problemBody.add(problemActions, BorderLayout.SOUTH);
        leftBody.add(problemBody, LEFT_TESTS);
        leftBody.add(versions, LEFT_VERSIONS);
        panel.add(leftBody, BorderLayout.CENTER);
        return panel;
    }

    // ══════════════════════════════════════════════════════════════════
    // Layout: Editor tab bar (file tab + version controls)
    // ══════════════════════════════════════════════════════════════════

    private JPanel buildEditorTabBar() {
        JPanel fileTab = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        fileTab.setOpaque(true);
        fileTab.setBackground(Theme.SURFACE);
        fileTab.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 4));
        fileTab.add(label("<>", Theme.MONO, Theme.TEXT_MUTED));
        JLabel fileName = sourceFileLabel;
        fileTab.add(fileName);
        modifiedDot = label("●", Theme.UI_SMALL, Theme.ACCENT);
        // Tamaño fijo: el punto aparece y desaparece sin mover la pestaña.
        modifiedDot.setPreferredSize(modifiedDot.getPreferredSize());
        modifiedDot.setText("");
        fileTab.add(modifiedDot);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.BACKGROUND);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        bar.add(fileTab, BorderLayout.WEST);
        return bar;
    }

    // ══════════════════════════════════════════════════════════════════
    // Layout: Global status bar (footer)
    // ══════════════════════════════════════════════════════════════════

    private JPanel buildStatusBar() {
        styleCombo(languageBox, 80);
        languageBox.setToolTipText(Texts.get("tooltip.language"));
        languageBox.getAccessibleContext().setAccessibleName(Texts.get("label.language"));
        languageBox.addActionListener(e -> languageChanged());
        styleCombo(jdkBox, 170);
        jdkBox.setToolTipText(Texts.get("tooltip.jdk"));
        jdkBox.getAccessibleContext().setAccessibleName(Texts.get("label.jdk"));
        jdkBox.addActionListener(e -> jdkChanged());
        ActionButton addJdk = new ActionButton(
                Texts.get("action.addJdk"), ActionButton.Style.GHOST);
        addJdk.setToolTipText(Texts.get("tooltip.addJdk"));
        addJdk.addActionListener(e -> addJdkFolder());

        // Ocupa el hueco que dejan los selectores: un mensaje largo se recorta en vez de empujarlos.
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        statusLabel.setFont(Theme.UI_SMALL);
        statusLabel.setIconTextGap(6);
        statusLabel.setBorder(BorderFactory.createEmptyBorder(2, 12, 2, 12));
        left.add(statusLabel, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        right.setOpaque(false);
        right.add(languageBox);
        right.add(jdkBox);
        right.add(addJdk);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(Theme.BACKGROUND);
        wrapper.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.OUTLINE));
        wrapper.add(left, BorderLayout.CENTER);
        wrapper.add(right, BorderLayout.EAST);
        return wrapper;
    }

    // ══════════════════════════════════════════════════════════════════
    // Panel toggle logic
    // ══════════════════════════════════════════════════════════════════

    private ToggleChip sideToggle(String text, String cardName) {
        ToggleChip chip = new ToggleChip(text, false);
        Dimension size = chip.getPreferredSize();
        chip.setPreferredSize(new Dimension(size.width + 12, size.height));
        chip.addActionListener(e -> showSideTab(chip.isSelected() ? cardName : null));
        return chip;
    }

    /** Muestra un panel del lado derecho, o lo oculta con null. Todas las vías pasan por aquí. */
    private void showSideTab(String cardName) {
        resultsToggle.setSelected("results".equals(cardName));
        consoleToggle.setSelected("console".equals(cardName));
        performanceToggle.setSelected("performance".equals(cardName));
        if (Objects.equals(cardName, activeSideTab)) {
            return;
        }
        boolean wasVisible = activeSideTab != null;
        activeSideTab = cardName;
        if (cardName != null) {
            sideCards.show(sideBody, cardName);
        }
        boolean visible = cardName != null;
        if (visible != wasVisible) {
            sideBody.setVisible(visible);
            rightDock.setVisible(true);
            hsplit.setDividerSize(visible ? 8 : 0);
            placeDivider();
        }
    }

    /** El icono del panel que ya se ve lo oculta; el otro icono cambia de panel. */
    private void toggleLeftTab(String tab) {
        if (leftPanelVisible && tab.equals(activeLeftTab)) {
            leftPanelWidth = outerSplit.getDividerLocation();
            leftPanelVisible = false;
            leftPanel.setVisible(false);
            outerSplit.setDividerSize(0);
            syncRail();
        } else {
            showLeftTab(tab);
        }
    }

    private void showLeftTab(String tab) {
        activeLeftTab = tab;
        leftTitle.setText(Texts.get(LEFT_TESTS.equals(tab) ? "leet.problem" : "panel.versions"));
        leftCards.show(leftBody, tab);
        if (!leftPanelVisible) {
            leftPanelVisible = true;
            leftPanel.setVisible(true);
            outerSplit.setDividerSize(4);
            outerSplit.setDividerLocation(leftPanelWidth);
        }
        syncRail();
    }

    private void syncRail() {
        activityRail.setExplorerActive(leftPanelVisible && LEFT_TESTS.equals(activeLeftTab));
        activityRail.setGitActive(leftPanelVisible && LEFT_VERSIONS.equals(activeLeftTab));
    }

    private void placeDivider() {
        int total = hsplit.getHeight();
        if (total > 0) {
            sideDividerPending = false;
            hsplit.setDividerLocation(activeSideTab == null
                    ? total - rightDock.getMinimumSize().height : Math.max(100, total - 300));
        } else {
            sideDividerPending = true;
            hsplit.resetToPreferredSizes();
        }
    }

    private void adaptSideWidth() {
        int width = (int) Math.max(280, Math.min(420, getWidth() * 0.30));
        if (sideWidth != width) {
            sideWidth = width;
            rightDock.setPreferredSize(new Dimension(sideWidth, 0));
            rightDock.revalidate();
            if (hsplit != null && hsplit.getDividerSize() > 0) {
                placeDivider();
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Dynamic UI updates
    // ══════════════════════════════════════════════════════════════════

    private void setStatus(StateIcon icon, String text) {
        statusLabel.setIcon(icon == StateIcon.IDLE ? null : icon);
        statusLabel.setText(text);
        statusLabel.setToolTipText(text);
        statusLabel.setForeground(icon == StateIcon.IDLE || icon == StateIcon.WORKING ? Theme.TEXT_MUTED : icon.color());
    }

    /** El resultado de la última compilación deja de valer en cuanto cambia el código. */
    private void resetEditorStatus() {
        setEditorStatus(StateIcon.IDLE, Texts.get("editor.notCompiled"), 0);
    }

    private void setEditorStatus(StateIcon icon, String text, int errors) {
        editorFooter.setStatus(icon, text, errors);
    }

    private void updateModifiedDot(boolean modified) {
        modifiedDot.setText(modified ? "●" : "");
    }

    private void updateTestBadge() {
        int count = testsPanel.getCaseCount();
        testCaseBadge.setText(Texts.format(count == 1 ? "tests.countOne" : "tests.countMany", String.valueOf(count)));
        testCaseBadge.setForeground(count == 0 ? Theme.WARNING : Theme.TEXT_MUTED);
    }

    private void showTestBanner(boolean allPassed, String summary) {
        bannerIcon.setIcon(allPassed ? StateIcon.OK : StateIcon.ERROR);
        bannerLabel.setText(summary);
        bannerLabel.setToolTipText(summary);
        bannerLabel.setForeground(allPassed ? Theme.SUCCESS : Theme.ERROR_TEXT);
        testResultBanner.setBackground(allPassed ? Theme.SUCCESS_FILL : Theme.ERROR_FILL);
        testResultBanner.setVisible(true);
    }

    /** Muestra el primer diagnóstico de compilación en la franja de resultados; los casos quedan pendientes. */
    private void showCompileBanner(String diagnostics) {
        String first = diagnostics.trim().split("\\R", 2)[0];
        bannerIcon.setIcon(StateIcon.ERROR);
        bannerLabel.setText(first.isEmpty() ? Texts.get("status.compileError")
                : Texts.get("status.compileError") + ": " + first);
        bannerLabel.setToolTipText(bannerLabel.getText());
        bannerLabel.setForeground(Theme.ERROR_TEXT);
        testResultBanner.setBackground(Theme.ERROR_FILL);
        testResultBanner.setVisible(true);
    }

    private void hideTestBanner() {
        testResultBanner.setVisible(false);
    }

    private void openSource(String fileName, int line) {
        if (fileName.equals(mainFileName(currentEnvironment()))) {
            codeEditor.goToLine(line);
        } else {
            Toast.show(this, StateIcon.IDLE, Texts.format("console.notInProject", fileName));
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Session management
    // ══════════════════════════════════════════════════════════════════

    private void loadSession(Session s) {
        testsPanel.commitEdit();
        session = s;
        problemPanel.load(s);
        testsPanel.setSignature(s.signature);
        codeEditor.setText(s.getCode());
        testsPanel.setState(s.getMethod(), s.getCases());
        problemLabel.setText(Texts.format("problem.format", s.getName()));
        syncControls(s);
        refreshVersions();
        store.writeState(false, s.getId());
        updateModifiedDot(false);
        updateTestBadge();
        // Los resultados en pantalla eran de la sesión anterior.
        hideTestBanner();
        results.clear();
        console.clear();
        metricsPanel.reset();
        runIndicator.finish(StateIcon.IDLE, Texts.get("status.ready"));
        resetEditorStatus();
        // Cargar no es editar: sin esto se volvía a guardar la sesión recién abierta y cambiaba su fecha.
        saveTimer.stop();
        refreshExamples();
        updateActions(false);
    }

    private void refreshExamples() {
        int previous = exampleBox.getSelectedIndex();
        exampleBox.removeAllItems();
        exampleIds.clear();
        for (TestCase c : testsPanel.snapshotCases()) if (c.example) {
            exampleIds.add(c.id);
            exampleBox.addItem(c.getName());
        }
        if (previous >= 0 && previous < exampleIds.size()) exampleBox.setSelectedIndex(previous);
        // «Probar ejemplo» solo existe si hay ejemplos marcados; «Abrir original» solo si hay enlace.
        if (exampleRun != null) {
            exampleRun.setEnabled(!exampleIds.isEmpty());
            exampleBox.setEnabled(!exampleIds.isEmpty());
        }
        if (openOriginal != null) {
            openOriginal.setEnabled(session != null && !session.origin.isEmpty());
        }
    }

    private void openOriginalLink() {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(session.origin));
        } catch (Exception ex) {
            Toast.show(this, StateIcon.ERROR, ex.getMessage());
        }
    }

    /** Muestra qué se comparte antes de elegir el archivo. Solo los ejemplos marcados salen de la sesión. */
    private void exportProblem() {
        try {
            problemPanel.validateDraft();
            saveNow();
            List<String> shared = new ArrayList<>();
            for (TestCase c : session.getCases()) {
                if (c.example) {
                    shared.add(c.getName());
                }
            }
            String preview = Texts.format("leet.exportPreview", String.valueOf(shared.size()),
                    shared.isEmpty() ? Texts.get("leet.noExamples") : String.join(", ", shared));
            if (javax.swing.JOptionPane.showConfirmDialog(this, preview, Texts.get("leet.export"),
                    javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.INFORMATION_MESSAGE)
                    != javax.swing.JOptionPane.OK_OPTION) {
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new java.io.File(fileNameFor(session.getName())));
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                codebench.storage.ProblemFiles.write(chooser.getSelectedFile().toPath(),
                        codebench.storage.ProblemFiles.exportProblem(session));
                Toast.show(this, StateIcon.OK, Texts.get("leet.exported"));
            }
        } catch (Exception ex) {
            Toast.show(this, StateIcon.ERROR, ex.getMessage());
        }
    }

    /** Nombre de archivo seguro a partir del título: sin barras ni caracteres prohibidos en Windows. */
    private static String fileNameFor(String title) {
        String safe = title == null ? "" : title.trim().replaceAll("[\\\\/:*?\"<>|]+", "-");
        return (safe.isEmpty() ? "problema" : safe) + ".codebench.json";
    }

    private void scheduleSave() {
        saveTimer.restart();
    }

    private void saveNow() {
        saveTimer.stop();
        if (session == null) {
            return;
        }
        session.setCode(codeEditor.getText());
        session.setMethod(testsPanel.getMethodName());
        session.getCases().clear();
        session.getCases().addAll(testsPanel.snapshotCases());
        session.touch(System.currentTimeMillis());
        boolean saved = store.save(session);
        store.writeState(false, session.getId());
        updateModifiedDot(!saved);
        if (!saved) {
            setStatus(StateIcon.ERROR, Texts.get("status.saveFailed"));
        }
    }

    private void saveVersion() {
        if (session == null) {
            return;
        }
        String name = "v" + (session.getVersions().size() + 1);
        session.getVersions().add(new Session.Version(name, System.currentTimeMillis(), codeEditor.getText()));
        saveNow();
        refreshVersions();
        Toast.show(this, StateIcon.OK, Texts.format("status.versionSaved", name));
    }

    private void loadSelectedVersion() {
        if (versionsList.getSelectedValue() != null) {
            applyVersion(versionsList.getSelectedValue());
        }
    }

    /** Sustituye el código del editor por el de una versión. Se puede deshacer desde el aviso. */
    private void applyVersion(Session.Version version) {
        if (activeRun != null) {
            return;
        }
        String before = codeEditor.getText();
        if (before.equals(version.getCode())) {
            Toast.show(this, StateIcon.IDLE, Texts.format("status.versionSame", version.getName()));
            return;
        }
        Session owner = session;
        codeEditor.setText(version.getCode());
        Toast.show(this, StateIcon.OK, Texts.format("status.versionLoaded", version.getName()),
                Texts.get("action.undo"), () -> {
                    if (session == owner) {
                        codeEditor.setText(before);
                    }
                });
    }

    private void refreshVersions() {
        versionsModel.clear();
        if (session == null) {
            return;
        }
        for (Session.Version v : session.getVersions()) {
            versionsModel.addElement(v);
        }
        if (!session.getVersions().isEmpty()) {
            versionsList.setSelectedIndex(session.getVersions().size() - 1);
        }
        updateActions(false);
    }

    private void switchSession() {
        if (activeRun != null) {
            return;
        }
        testsPanel.commitEdit();
        saveNow();
        Session chosen = SessionsDialog.choose(this, store);
        if (chosen != null && (session == null || !chosen.getId().equals(session.getId()))) {
            loadSession(chosen);
            codeEditor.requestFocusInWindow();
        }
    }

    private void closeSession() {
        if (activeRun != null) {
            return;
        }
        saveNow();
        setVisible(false);
        Session next = SessionsDialog.choose(null, store);
        if (next == null) {
            store.writeState(true, session == null ? null : session.getId());
            if (homeAction != null) {
                homeAction.run();
            } else {
                System.exit(0);
            }
            return;
        }
        loadSession(next);
        setVisible(true);
        codeEditor.requestFocusInWindow();
    }

    private void onClose() {
        if (activeRun != null) {
            activeRun.stop();
        }
        testsPanel.commitEdit();
        saveNow();
        store.writeState(true, session == null ? null : session.getId());
        if (homeAction != null) {
            homeAction.run();
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Environment / toolchain management (unchanged)
    // ══════════════════════════════════════════════════════════════════

    private Environment currentEnvironment() {
        Language language = (Language) languageBox.getSelectedItem();
        Toolchain toolchain = (Toolchain) jdkBox.getSelectedItem();
        if (toolchain == null && !toolchains.isEmpty()) {
            toolchain = toolchains.get(0);
        }
        return new Environment(language == null ? Language.JAVA : language, toolchain,
                JdkLocator.kotlinCompiler(toolchains));
    }

    private void reloadToolchains(Toolchain keep) {
        controlsUpdating = true;
        try {
            toolchains = JdkLocator.find(config.getExtraJdkFolders());
            jdkBox.removeAllItems();
            for (Toolchain t : toolchains) {
                jdkBox.addItem(t);
            }
            if (keep != null) {
                selectToolchain(keep.getHome());
            }
            refreshLanguageChoices((Language) languageBox.getSelectedItem());
        } finally {
            controlsUpdating = false;
        }
    }

    private boolean selectToolchain(Path home) {
        for (int i = 0; i < jdkBox.getItemCount(); i++) {
            if (sameFolder(jdkBox.getItemAt(i).getHome(), home)) {
                jdkBox.setSelectedIndex(i);
                return true;
            }
        }
        return false;
    }

    private static boolean sameFolder(Path a, Path b) {
        return a.toAbsolutePath().normalize().toString()
                .equalsIgnoreCase(b.toAbsolutePath().normalize().toString());
    }

    private void syncControls(Session s) {
        boolean missing = false;
        controlsUpdating = true;
        try {
            refreshLanguageChoices(Language.fromName(s.getLanguage()));
            languageBox.setSelectedItem(Language.fromName(s.getLanguage()));
            codeEditor.setLanguage(Language.fromName(s.getLanguage()));
            sourceFileLabel.setText("Solution" + Language.fromName(s.getLanguage()).getExtension());
            if (s.getJdkHome() != null && !selectToolchain(Paths.get(s.getJdkHome()))) {
                missing = true;
            }
            if (s.getJdkHome() == null || missing) {
                if (jdkBox.getItemCount() > 0) {
                    jdkBox.setSelectedIndex(0);
                }
            }
        } finally {
            controlsUpdating = false;
        }
        if (missing) {
            Toolchain used = (Toolchain) jdkBox.getSelectedItem();
            setStatus(StateIcon.WARNING, Texts.format("status.jdkUnavailable",
                    (used == null ? Texts.get("status.none") : used.getVersion())));
        }
    }

    /**
     * Kotlin solo se ofrece si hay un JDK 17 o posterior para su compilador. Si la sesión ya es Kotlin se mantiene,
     * para no cambiarla en silencio: al ejecutar se indica qué JDK falta.
     */
    private void refreshLanguageChoices(Language keep) {
        boolean kotlinOk = JdkLocator.kotlinCompiler(toolchains) != null;
        List<Language> choices = new ArrayList<>();
        for (Language language : Language.values()) {
            if (language != Language.KOTLIN || kotlinOk || keep == Language.KOTLIN) {
                choices.add(language);
            }
        }
        boolean wasUpdating = controlsUpdating;
        controlsUpdating = true;
        try {
            languageBox.setModel(new DefaultComboBoxModel<>(choices.toArray(new Language[0])));
            languageBox.setSelectedItem(keep == null ? Language.JAVA : keep);
        } finally {
            controlsUpdating = wasUpdating;
        }
    }

    private void languageChanged() {
        if (controlsUpdating || session == null) {
            return;
        }
        Language now = (Language) languageBox.getSelectedItem();
        Language before = Language.fromName(session.getLanguage());
        if (now == null || now == before) {
            return;
        }
        if (codeEditor.getText().equals(Session.sampleFor(before.name()))) {
            codeEditor.setText(Session.sampleFor(now.name()));
        }
        if (sameCases(testsPanel.snapshotCases(), Session.defaultCases(before.name()))) {
            testsPanel.setState(testsPanel.getMethodName(), Session.defaultCases(now.name()));
        }
        session.setLanguage(now.name());
        codeEditor.setLanguage(now);
        sourceFileLabel.setText("Solution" + now.getExtension());
        scheduleSave();
    }

    private static boolean sameCases(List<TestCase> a, List<TestCase> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).getInput().equals(b.get(i).getInput())
                    || !a.get(i).getExpected().equals(b.get(i).getExpected())) {
                return false;
            }
        }
        return true;
    }

    private void jdkChanged() {
        if (controlsUpdating || session == null) {
            return;
        }
        Toolchain t = (Toolchain) jdkBox.getSelectedItem();
        session.setJdkHome(t == null ? null : t.getHome().toString());
        scheduleSave();
    }

    private void addJdkFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(Texts.get("chooser.jdkTitle"));
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        int before = toolchains.size();
        Toolchain current = (Toolchain) jdkBox.getSelectedItem();
        config.addJdkFolder(chooser.getSelectedFile().toPath());
        reloadToolchains(current);
        int added = toolchains.size() - before;
        if (added > 0) {
            setStatus(StateIcon.OK, Texts.format("status.jdkAdded", added));
        } else {
            setStatus(StateIcon.WARNING, Texts.get("status.noNewJdk"));
        }
    }

    private static void styleCombo(JComboBox<?> box, int width) {
        box.setFont(Theme.UI_SMALL);
        box.setBackground(Theme.SURFACE);
        box.setForeground(Theme.TEXT);
        box.setPreferredSize(new Dimension(width, 32));
    }

    private void openComparison() {
        if (activeRun != null) {
            return;
        }
        testsPanel.commitEdit();
        List<VersionComparator.Candidate> candidates = new ArrayList<>();
        candidates.add(new VersionComparator.Candidate(Texts.get("candidate.editor"), codeEditor.getText()));
        if (session != null) {
            for (Session.Version v : session.getVersions()) {
                candidates.add(new VersionComparator.Candidate(v.getName(), v.getCode()));
            }
        }
        ComparisonDialog.show(this, candidates, testsPanel.getMethodName(), testsPanel.snapshotCases(),
                currentEnvironment());
    }

    private static String formatDate(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(DATE);
    }

    // ══════════════════════════════════════════════════════════════════
    // Keyboard shortcuts
    // ══════════════════════════════════════════════════════════════════

    private void installShortcuts() {
        JComponent root = getRootPane();
        bindShortcut(root, "control ENTER", "cb-shortcut-run", e -> runSelectedTest());
        bindShortcut(root, "control shift ENTER", "cb-shortcut-run-all", e -> runAllTests());
        bindShortcut(root, "control shift C", "cb-shortcut-compare", e -> openComparison());
        bindShortcut(root, "F1", "cb-shortcut-help", e -> openHelp());
        bindShortcut(root, "control F", "cb-shortcut-find", e -> codeEditor.showSearch());
        bindShortcut(root, "control shift F", "cb-shortcut-find-global", e -> codeEditor.showSearch());
        bindShortcut(root, "control F2", "cb-shortcut-stop", e -> stopRun());
        bindShortcut(root, "control S", "cb-shortcut-save", e -> saveOnRequest());
        bindShortcut(root, "control L", "cb-shortcut-clear", e -> {
            if ("console".equals(activeSideTab)) {
                console.clear();
            } else if ("results".equals(activeSideTab) && activeRun == null) {
                results.clear();
                hideTestBanner();
            }
        });
    }

    private void saveOnRequest() {
        testsPanel.commitEdit();
        saveNow();
        if (modifiedDot.getText().isEmpty()) {
            setStatus(StateIcon.OK, Texts.get("status.saved"));
        }
    }

    private static void bindShortcut(JComponent component, String keyText, String name,
                                     java.awt.event.ActionListener listener) {
        component.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(keyText), name);
        component.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                listener.actionPerformed(e);
            }
        });
    }

    private void openHelp() {
        HelpDialog.show(this);
    }

    private void openSettings() {
        if (SettingsDialog.show(this, config)) {
            setStatus(StateIcon.OK, Texts.get("status.languageSaved"));
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Execution
    // ══════════════════════════════════════════════════════════════════

    /** Marca el inicio de un trabajo: el botón principal pasa a Detener y se bloquea lo que no se puede mezclar. */
    private void begin(StoppableWorker<?, ?> worker, String message) {
        activeRun = worker;
        updateActions(false);
        runIndicator.start(message);
        worker.execute();
    }

    private void end(StateIcon icon, String message) {
        activeRun = null;
        updateActions(false);
        // El resultado vive en el indicador y en la franja; la barra inferior solo vuelve a «Listo».
        setStatus(StateIcon.IDLE, RunOutcome.statusBarText());
        runIndicator.finish(icon, message);
    }

    private void progress(StoppableWorker<?, ?> worker, String message) {
        if (activeRun == worker && !worker.isStopped()) {
            runIndicator.progress(message);
        }
    }

    /** Pide parar. Los botones vuelven a su estado cuando el proceso ha terminado de verdad. */
    private void stopRun() {
        if (activeRun == null || activeRun.isStopped()) {
            return;
        }
        activeRun.stop();
        updateActions(true);
        runIndicator.progress(Texts.get("status.stopping"));
    }

    private void updateActions(boolean stopping) {
        boolean busy = activeRun != null;
        runButton.setStyle(busy ? ActionButton.Style.STOP : ActionButton.Style.PRIMARY);
        runButton.setText(Texts.get(stopping ? "status.stopping" : busy ? "action.stop" : "leet.tryCase"));
        runButton.setToolTipText(Texts.get(busy ? "tooltip.stop" : testsPanel.hasSelection() ? "tooltip.tryCase" : "leet.selectCase"));
        runButton.getAccessibleContext().setAccessibleDescription(runButton.getToolTipText());
        testsPanel.setBusy(busy);
        runButton.setEnabled(!stopping && (busy || testsPanel.hasSelection()));
        runAllButton.setEnabled(!busy);
        compareButton.setEnabled(!busy);
        mainAction.setEnabled(!busy);
        sessionsButton.setEnabled(!busy);
        loadButton.setEnabled(!busy && versionsList.getSelectedValue() != null);
        testsPanel.setGenerateEnabled(!busy);
    }

    private void runSolution() {
        if (activeRun != null) {
            return;
        }
        metricsPanel.reset();
        console.clear();
        codeEditor.setDiagnostics(null);
        showSideTab("console");

        final String source = codeEditor.getText();
        final String sessionId = session == null ? null : session.getId();
        final Environment env = currentEnvironment();
        console.line(ConsoleView.Kind.INFO, Texts.format("onlicode.runStart", mainFileName(env)));
        begin(new StoppableWorker<ExecutionResult, Void>() {
            @Override
            protected ExecutionResult work() {
                return runner.run(source, MAIN_CLASS, CodeRunner.DEFAULT_TIMEOUT_MS, env);
            }

            @Override
            protected void done() {
                if (isStopped()) {
                    console.closingLine(ConsoleView.Kind.WARNING, Texts.get("status.stopped"));
                    end(StateIcon.WARNING, Texts.get("status.stopped"));
                    return;
                }
                try {
                    ExecutionResult result = get();
                    end(statusIcon(result.getStatus()), statusText(result.getStatus()));
                    showResult(result, source, env);
                    recordRun(sessionId, result);
                } catch (Exception ex) {
                    failInternally(console, ex);
                }
            }
        }, Texts.get("status.compiling"));
    }

    private void failInternally(ConsoleView view, Exception ex) {
        AppLog.error("Fallo al mostrar una ejecución", ex);
        end(StateIcon.ERROR, Texts.get("status.internalError"));
        view.closingLine(ConsoleView.Kind.ERROR, Texts.format("error.internal", String.valueOf(ex.getMessage())));
    }

    private void runAllTests() {
        runTests(false);
    }

    private void runSelectedTest() {
        if (activeRun != null) {
            return;
        }
        if (testsPanel.hasSelection()) {
            runTests(true);
        } else {
            Toast.show(this, StateIcon.WARNING, Texts.get("leet.selectCase"));
        }
    }

    private void runTests(boolean selectedOnly) {
        if (activeRun != null) {
            return;
        }
        try { problemPanel.validateDraft(); }
        catch (RuntimeException ex) { Toast.show(this, StateIcon.ERROR, ex.getMessage()); return; }
        testsPanel.setSignature(session.signature);
        // Lo que se esté escribiendo en una celda cuenta para esta ejecución.
        testsPanel.commitEdit();
        String typedError = testsPanel.firstTypedError(selectedOnly);
        if (typedError != null) {
            Toast.show(this, StateIcon.WARNING, Texts.format("leet.typedError", typedError));
            return;
        }
        results.clear();
        hideTestBanner();
        codeEditor.setDiagnostics(null);
        showSideTab("results");

        final String source = codeEditor.getText();
        final String method = testsPanel.getMethodName();
        final String caseScope = selectedOnly ? testsPanel.selectedCaseName() : null;
        final List<TestCase> cases = testsPanel.beginRun(selectedOnly);
        if (cases.isEmpty() && testsPanel.getCaseCount() > 0) {
            Toast.show(this, StateIcon.WARNING, Texts.get("tests.noExpectedHint"));
            return;
        }
        final String sessionId = session == null ? null : session.getId();
        results.line(ConsoleView.Kind.INFO, Texts.format("tests.start", String.valueOf(cases.size())));
        final Environment env = currentEnvironment();

        begin(new StoppableWorker<TestRunReport, Void>() {
            @Override
            protected TestRunReport work() {
                return testRunner.runAll(source, MAIN_CLASS, method, cases, CodeRunner.DEFAULT_TIMEOUT_MS, env,
                        new TestRunner.Progress() {
                            @Override
                            public void started(int index) {
                                SwingUtilities.invokeLater(() -> caseStarted(index));
                            }

                            @Override
                            public void finished(TestResult result) {
                                SwingUtilities.invokeLater(() -> caseFinished(result));
                            }
                        });
            }

            private void caseStarted(int index) {
                if (!isStopped()) {
                    testsPanel.showRunning(index);
                    progress(this, Texts.format("status.testingCase", String.valueOf(index + 1),
                            String.valueOf(cases.size())));
                }
            }

            /** Cada caso se muestra al terminar, sin esperar a los demás. */
            private void caseFinished(TestResult result) {
                if (!isStopped()) {
                    testsPanel.showResult(result);
                    printCase(result, cases.get(result.getIndex()));
                }
            }

            @Override
            protected void done() {
                if (isStopped()) {
                    testsPanel.cancelRun();
                    results.closingLine(ConsoleView.Kind.WARNING, Texts.get("status.stopped"));
                    end(StateIcon.WARNING, Texts.get("status.stopped"));
                    return;
                }
                testsPanel.endRun();
                if (!source.equals(codeEditor.getText())) testsPanel.staleResults();
                try {
                    showTestReport(get(), source, sessionId, env, caseScope);
                } catch (Exception ex) {
                    failInternally(results, ex);
                }
            }
        }, Texts.get("status.compilingOnly"));
    }

    private void openGenerator() {
        if (activeRun != null) {
            return;
        }
        List<VersionComparator.Candidate> references = new ArrayList<>();
        references.add(new VersionComparator.Candidate(Texts.get("candidate.editor"), codeEditor.getText()));
        if (session != null) {
            for (Session.Version v : session.getVersions()) {
                references.add(new VersionComparator.Candidate(v.getName(), v.getCode()));
            }
        }
        String problem = CaseGenerator.unsupported(session == null ? null : session.signature);
        if (problem != null) {
            Toast.show(this, StateIcon.WARNING, Texts.get(problem));
            return;
        }
        GeneratorDialog.Choice choice = GeneratorDialog.show(this, references, GeneratorDialog.randomSeed());
        if (choice != null) {
            runGenerated(choice);
        }
    }

    private void runGenerated(GeneratorDialog.Choice choice) {
        final List<TestCase> generated = CaseGenerator.generate(choice.settings, session.signature,
                choice.reference.getName(), choice.reference.getCode());
        final String refCode = choice.reference.getCode();
        final String method = testsPanel.getMethodName();
        final Environment env = currentEnvironment();
        final Session owner = session;
        begin(new StoppableWorker<TestRunReport, Void>() {
            @Override
            protected TestRunReport work() {
                return testRunner.runAll(refCode, MAIN_CLASS, method, generated,
                        CodeRunner.DEFAULT_TIMEOUT_MS, env);
            }

            @Override
            protected void done() {
                if (isStopped() || session != owner) {
                    end(StateIcon.WARNING, Texts.get("status.stopped"));
                    return;
                }
                try {
                    showGenerated(get(), generated);
                } catch (Exception ex) {
                    failInternally(results, ex);
                }
            }
        }, Texts.get("gen.running"));
    }

    private void showGenerated(TestRunReport report, List<TestCase> generated) {
        if (!report.isCompiled()) {
            results.clear();
            hideTestBanner();
            results.append(ConsoleView.Kind.ERR, report.getCompileMessages());
            showSideTab("results");
            end(StateIcon.ERROR, Texts.get("gen.refNoCompile"));
            return;
        }
        int missing = 0;
        for (TestResult r : report.getResults()) {
            TestCase c = generated.get(r.getIndex());
            if (r.getStatus() == TestResult.Status.FAILED) {
                c.setExpected(r.getActual());
                c.hasExpected = true;
            } else {
                missing++;
            }
        }
        testsPanel.addCases(generated);
        if (missing == 0) {
            end(StateIcon.OK, Texts.format("gen.done", String.valueOf(generated.size())));
        } else {
            end(StateIcon.WARNING, Texts.format("gen.partial", String.valueOf(missing)));
        }
    }

    private void printCase(TestResult r, TestCase c) {
        StringBuilder text = new StringBuilder();
        text.append('[').append(r.getStatus().getTag()).append("] ")
                .append(r.getIndex() + 1).append(" · ").append(c.getName())
                .append(Texts.get("tests.obtained")).append(r.getActual().isEmpty()
                        ? Texts.get("tests.emptyValue") : r.getActual().replace('\n', ' '))
                .append(Texts.get("tests.expected")).append(c.getExpected().trim());
        if (r.getStatus() == TestResult.Status.PASSED) {
            text.append(" · ").append(millis(r.getRunNanos() / 1_000_000.0));
        }
        results.line(r.getStatus() == TestResult.Status.PASSED ? ConsoleView.Kind.OK
                : r.getStatus() == TestResult.Status.TIMEOUT ? ConsoleView.Kind.WARNING
                : ConsoleView.Kind.ERROR, text.toString());
        if (!r.getMessage().isEmpty()) {
            results.line(ConsoleView.Kind.ERR, "        " + r.getMessage());
        }
    }

    /** Marca los errores en el editor, salvo que el código haya cambiado mientras se compilaba. */
    private void showDiagnostics(String compilerOutput, String source, Environment env) {
        if (source.equals(codeEditor.getText())) {
            codeEditor.setDiagnostics(CompileDiagnostics.errorsFor(compilerOutput, mainFileName(env)));
        }
    }

    /** {@code caseScope} es el nombre del caso si solo se probó una fila; {@code null} si se probaron todas. */
    private void showTestReport(TestRunReport report, String source, String sessionId, Environment env, String caseScope) {
        showDiagnostics(report.getCompileMessages(), source, env);
        if (!report.isCompiled()) {
            results.append(ConsoleView.Kind.ERR, report.getCompileMessages());
            console.clear();
            console.line(ConsoleView.Kind.INFO, Texts.get("console.compile"));
            console.append(ConsoleView.Kind.ERR, report.getCompileMessages());
            showCompileBanner(report.getCompileMessages());
            end(StateIcon.ERROR, Texts.get("status.compileError"));
            setEditorStatus(StateIcon.ERROR, Texts.get("status.compileError"), codeEditor.getErrorCount());
            return;
        }
        if (source.equals(codeEditor.getText())) {
            setEditorStatus(StateIcon.OK, Texts.get("editor.compiled"), 0);
        }
        int passed = 0;
        for (TestResult r : report.getResults()) {
            if (r.getStatus() == TestResult.Status.PASSED) {
                passed++;
            }
        }
        int total = report.getResults().size();
        boolean allPassed = passed == total;
        RunOutcome outcome = RunOutcome.tests(passed, total, caseScope);
        results.closingLine(allPassed ? ConsoleView.Kind.OK : ConsoleView.Kind.ERROR, outcome.summary());
        showTestBanner(allPassed, outcome.summary());
        end(outcome.icon(), outcome.indicatorText());
        record(sessionId, "run_all", allPassed ? "PASSED" : "FAILED",
                Texts.format("tests.passed", passed, total), null, null, null, null, null, null);
    }

    private void record(String sessionId, String kind, String status, String summary, Double compileMs,
                        Double runMs, Double jvmMs, Long heapUsed, Long heapMax, Long jvmUsed) {
        if (sessionId == null) {
            return;
        }
        history.thenAcceptAsync(h -> {
            if (h != null) {
                h.record(sessionId, kind, status, summary, compileMs, runMs, jvmMs, heapUsed, heapMax, jvmUsed);
            }
        }, HISTORY_WRITER);
    }

    private void recordRun(String sessionId, ExecutionResult r) {
        ExecutionMetrics m = r.getMetrics();
        record(sessionId, "run", r.getStatus().name(), r.getMessage(),
                ms(r.getCompileNanos()), ms(r.getRunNanos()), ms(r.getJvmNanos()),
                bytes(m.getHeapUsedBytes()), bytes(m.getHeapMaxBytes()), bytes(m.getJvmUsedBytes()));
    }

    private static Double ms(long nanos) {
        return nanos < 0 ? null : nanos / 1_000_000.0;
    }

    private static Long bytes(long value) {
        return value < 0 ? null : value;
    }

    private static String mainFileName(Environment env) {
        return MAIN_CLASS + env.getLanguage().getExtension();
    }

    private void showResult(ExecutionResult result, String source, Environment env) {
        showDiagnostics(result.getCompileOutput(), source, env);
        ExecutionResult.Status status = result.getStatus();
        if (status == ExecutionResult.Status.COMPILE_ERROR) {
            setEditorStatus(StateIcon.ERROR, Texts.get("status.compileError"), codeEditor.getErrorCount());
        } else if (source.equals(codeEditor.getText())) {
            setEditorStatus(StateIcon.OK, Texts.format("editor.compiledIn",
                    String.format(java.util.Locale.ROOT, "%.0f", result.getCompileMillis())), 0);
        }

        hideTestBanner();
        results.clear();
        results.append(statusKind(status), row("results.status", statusText(status)));
        results.append(ConsoleView.Kind.OUT, row("results.compile", millis(result.getCompileMillis()))
                + row("results.run", millis(result.getRunMillis()))
                + row("results.jvm", millis(result.getJvmMillis()))
                + row("results.exit", status == ExecutionResult.Status.OK
                        ? "0" : String.valueOf(result.getExitCode()))
                + row("results.detail", result.getMessage()));
        metricsPanel.show(result);
        printConsole(result);
    }

    private static String row(String labelKey, String value) {
        return String.format("%-24s%s\n", Texts.get(labelKey), value);
    }

    private static String millis(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f ms", value);
    }

    private void printConsole(ExecutionResult result) {
        section("console.compile", ConsoleView.Kind.ERR, result.getCompileOutput());
        section("console.stdout", ConsoleView.Kind.OUT, result.getStdout());
        section("console.stderr", ConsoleView.Kind.ERR, result.getStderr());
        if (result.getCompileOutput().isEmpty() && result.getStdout().isEmpty() && result.getStderr().isEmpty()) {
            console.line(ConsoleView.Kind.INFO, Texts.get("console.noOutput"));
        }
        // Con muchos errores interesa el primero; la salida del programa se lee también desde el principio.
        console.closingLine(statusKind(result.getStatus()), statusText(result.getStatus()));
        console.scrollToStart();
    }

    private void section(String titleKey, ConsoleView.Kind kind, String text) {
        if (!text.isEmpty()) {
            console.line(ConsoleView.Kind.INFO, Texts.get(titleKey));
            console.append(kind, text.endsWith("\n") ? text : text + "\n");
        }
    }

    private static String statusText(ExecutionResult.Status status) {
        switch (status) {
            case OK:
                return Texts.get("status.ok");
            case COMPILE_ERROR:
                return Texts.get("status.compileError");
            case RUNTIME_ERROR:
                return Texts.get("status.runtimeError");
            case TIMEOUT:
                return Texts.get("status.timeout");
            case INTERNAL_ERROR:
            default:
                return Texts.get("status.internalError");
        }
    }

    private static StateIcon statusIcon(ExecutionResult.Status status) {
        switch (status) {
            case OK:
                return StateIcon.OK;
            case TIMEOUT:
                return StateIcon.WARNING;
            default:
                return StateIcon.ERROR;
        }
    }

    private static ConsoleView.Kind statusKind(ExecutionResult.Status status) {
        switch (status) {
            case OK:
                return ConsoleView.Kind.OK;
            case TIMEOUT:
                return ConsoleView.Kind.WARNING;
            default:
                return ConsoleView.Kind.ERROR;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Window management (unchanged)
    // ══════════════════════════════════════════════════════════════════

    private void installDragging(JComponent header) {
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
                if (isMaximized()) {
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
        header.addMouseListener(drag);
        header.addMouseMotionListener(drag);
    }

    private boolean isMaximized() {
        return (getExtendedState() & MAXIMIZED_BOTH) == MAXIMIZED_BOTH;
    }

    private void toggleMaximize() {
        setExtendedState(isMaximized() ? Frame.NORMAL : Frame.MAXIMIZED_BOTH);
    }

    private void minimize() {
        setExtendedState(getExtendedState() | ICONIFIED);
    }

    private void closeWindow() {
        processWindowEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING));
    }

    // ══════════════════════════════════════════════════════════════════
    // UI utilities (unchanged)
    // ══════════════════════════════════════════════════════════════════

    private static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    private static JScrollPane scroll(Component view) {
        JScrollPane pane = new JScrollPane(view);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setOpaque(false);
        pane.getViewport().setBackground(Theme.SURFACE);
        pane.getViewport().setOpaque(true);
        return pane;
    }

}
