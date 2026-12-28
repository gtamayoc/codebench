import codebench.Main;
import codebench.engine.TestCase;
import codebench.i18n.Texts;
import codebench.storage.*;
import codebench.ui.*;
import java.awt.*;
import java.awt.datatransfer.Transferable;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.text.JTextComponent;

/**
 * Desktop regression check. Run from a disposable directory with an absolute classpath.
 *
 * <p>Todo el manejo es sintético: los clics, las teclas y los arrastres se despachan como eventos de Swing, nunca con
 * {@code java.awt.Robot}. Por eso se puede ejecutar en un escritorio de Windows aparte
 * ({@code tools/run-desktop-check.ps1}) sin tocar el teclado ni el ratón del usuario.
 */
public final class LeetNavigationCheck {
    private static int checks;
    private static final java.util.List<String> observations = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("A Windows desktop is required");
        if (Files.exists(Paths.get("workspace"))) throw new IllegalStateException("Run in a fresh disposable directory");
        // El portapapeles es de toda la sesión de Windows, también si la prueba corre en otro escritorio:
        // con -Dcheck.noClipboard=true no se lee, no se escribe y se omite Copiar solución.
        boolean useClipboard = !Boolean.getBoolean("check.noClipboard");
        Transferable clipboard = useClipboard ? Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null) : null;
        int exitCode = 1;
        try {
            SessionStore store = new SessionStore(Paths.get("workspace"));
            Session old = Session.createNew("Saved before navigation change", System.currentTimeMillis());
            if (args.length > 0) {
                old = new SessionStore(Paths.get(args[0])).list().get(0);
            }
            store.save(old);
            Main.main(new String[0]);
            chooseMode("leetCard");
            SessionsDialog sessions = window(SessionsDialog.class);
            click(sessions, "action.open");
            MainWindow leet = window(MainWindow.class);
            MainWindow savedWindow = leet;
            check(edt(() -> ((Session) field(savedWindow, "session")).getId()).equals(old.getId()), "open saved session");
            verifyLayout(leet, "saved");
            closeLeet(leet);

            chooseMode("leetCard");
            sessions = window(SessionsDialog.class);
            click(sessions, "action.newSession");
            ProblemDialog problem = window(ProblemDialog.class);
            click(problem, "leet.sample");
            capture(problem, "create-problem.png");
            String statementText = "Enunciado QA: indica si la secuencia es una progresión aritmética.";
            edt(() -> { ((JTextArea) field(field(problem, "panel"), "statement")).setText(statementText); return null; });
            click(problem, "leet.create");
            leet = window(MainWindow.class);
            checkSampleFicha(leet, statementText);
            verifyLayout(leet, "new");
            checkDesktopInput(leet);
            runWorkflow(leet, false);
            MainWindow javaWindow = leet;
            String savedId = edt(() -> ((Session) field(javaWindow, "session")).getId());
            checkHistory(savedId);
            checkDialogs(javaWindow);
            checkExport(javaWindow);
            closeLeet(leet);
            Session persisted = store.load(savedId);
            check(persisted != null && persisted.getVersions().size() == 2, "versions saved");
            check(persisted.notes.equals("QA notes"), "notes saved");
            check(persisted.statement.equals(statementText), "statement saved");
            check(persisted.getCases().size() == 1, "cases saved");

            chooseMode("leetCard");
            sessions = window(SessionsDialog.class);
            click(sessions, "action.open");
            leet = window(MainWindow.class);
            MainWindow reopened = leet;
            check(edt(() -> ((CodeEditor) field(reopened, "codeEditor")).getText()).contains("solve"), "code reopened");
            check(edt(() -> ((JTextArea) field(field(reopened, "problemPanel"), "statement")).getText()).equals(statementText), "statement reopened");
            checkTypedCase(reopened, "Java");
            if (useClipboard) checkCopySolution(reopened);
            else observe("Copiar solución omitido: no se toca el portapapeles del usuario");
            closeLeet(leet);

            Session kotlin = Session.createNew("Kotlin navigation", System.currentTimeMillis());
            kotlin.setLanguage("KOTLIN");
            kotlin.setCode(Session.SAMPLE_KOTLIN);
            store.save(kotlin);
            chooseMode("leetCard");
            sessions = window(SessionsDialog.class);
            click(sessions, "action.open");
            leet = window(MainWindow.class);
            runWorkflow(leet, true);
            checkTypedAndGenerate(leet);
            closeLeet(leet);

            checkImport();
            checkOnliCode();
            edt(() -> { Texts.setLanguage("en"); return null; });
            MainWindow english = edt(() -> {
                MainWindow w = new MainWindow(store, java.util.concurrent.CompletableFuture.completedFuture(null), kotlin);
                w.setVisible(true);
                return w;
            });
            verifyLayout(english, "english");
            checkOnliCodeEnglish();
            System.out.println("Observaciones (" + observations.size() + "):");
            observations.forEach(line -> System.out.println("  " + line));
            System.out.println("Leet navigation checks passed: " + checks);
            exitCode = 0;
        } catch (Throwable error) {
            error.printStackTrace();
        } finally {
            try {
                if (clipboard != null) Toolkit.getDefaultToolkit().getSystemClipboard().setContents(clipboard, null);
            } catch (IllegalStateException clipboardBusy) {
                System.out.println("No se pudo restaurar el portapapeles: " + clipboardBusy.getMessage());
            }
            edt(() -> { for (Window w : Window.getWindows()) w.dispose(); return null; });
            System.exit(exitCode);
        }
    }

    private static void chooseMode(String name) throws Exception {
        LauncherWindow launcher = window(LauncherWindow.class);
        click((AbstractButton) field(launcher, name));
    }

    private static void closeLeet(MainWindow w) throws Exception {
        edt(() -> { w.dispatchEvent(new WindowEvent(w, WindowEvent.WINDOW_CLOSING)); return null; });
        window(LauncherWindow.class);
    }

    private static void verifyLayout(MainWindow w, String name) throws Exception {
        for (int width : new int[]{1140, 820}) {
            edt(() -> { w.setSize(width, width == 820 ? 540 : 720); return null; });
            Thread.sleep(250);
            for (String tab : new String[]{"resultsToggle", "consoleToggle", "performanceToggle"}) {
                AbstractButton button = (AbstractButton) field(w, tab);
                check(edt(() -> button.isShowing() && button.getWidth() >= button.getPreferredSize().width), "visible output tab " + tab);
                click(button);
                click(button);
            }
            AbstractButton results = (AbstractButton) field(w, "resultsToggle");
            if (!edt(results::isSelected)) click(results);
            TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");
            AbstractButton fold = (AbstractButton) field(cases, "foldDetail");
            click(fold);
            check(edt(fold::isShowing), "detail control survives collapse");
            click(fold);
            check(edt(() -> ((Component) field(cases, "detailPanel")).isShowing()), "detail can reopen");
            JTable table = (JTable) field(cases, "table");
            check(edt(() -> table.getVisibleRect().height >= table.getRowHeight()), "at least one case row visible");
            listControls(w, "leet-" + name + "-" + width);
            capture(w, name + "-" + width + ".png");
        }
        // Cambio de altura sin cambio de ancho: el divisor debe seguir dejando visible la tabla.
        TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");
        JTable table = (JTable) field(cases, "table");
        edt(() -> { w.setSize(1140, 600); return null; });
        Thread.sleep(250);
        check(edt(() -> table.getVisibleRect().height >= table.getRowHeight()), "case row visible after height-only change " + name);
        edt(() -> { w.setSize(1140, 720); return null; });
        Thread.sleep(250);
    }

    private static void runWorkflow(MainWindow w, boolean kotlin) throws Exception {
        CodeEditor editor = (CodeEditor) field(w, "codeEditor");
        TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");
        String code = kotlin
                ? "class Solution { fun solve(value:Int):Int = value + 1 }\nfun main() { println(42) }"
                : "class Solution { public int solve(int value) { return value + 1; } public static void main(String[] args) { System.out.println(42); } }";
        edt(() -> {
            editor.setText(code);
            cases.setState("solve", Collections.singletonList(new TestCase("Case 1", "1", "2")));
            ((JTable) field(cases, "table")).setRowSelectionInterval(0, 0);
            ProblemPanel panel = (ProblemPanel) field(w, "problemPanel");
            ((JTextArea) field(panel, "notes")).setText("QA notes");
            return null;
        });
        click((AbstractButton) field(w, "runButton"));
        waitRun(w);
        check(edt(() -> ((JTextArea) field(cases, "actualDetail")).getText()).startsWith("2"), "selected case result " + kotlin);
        // US-013: el resumen completo de la ejecución solo debe verse en la franja de resultados.
        String summary = Texts.format("tests.scopeOne", "Case 1", 1, 1);
        java.util.List<String> summaryHits = occurrences(w, summary);
        observe("summary shown " + summaryHits.size() + " time(s) " + (kotlin ? "kotlin" : "java") + " " + summaryHits);
        capture(w, kotlin ? "kotlin-result.png" : "java-result.png");
        JTable caseTable = (JTable) field(cases, "table");
        check(edt(() -> caseTable.getVisibleRect().height >= caseTable.getRowHeight()), "case row visible after execution");
        click((AbstractButton) field(w, "runAllButton"));
        waitRun(w);
        edt(() -> { ((JTextArea) field(cases, "expectedDetail")).setText("9"); return null; });
        click((AbstractButton) field(w, "runButton"));
        waitRun(w);
        check(edt(() -> ((JLabel) field(cases, "detailStatus")).getText()).contains(codebench.engine.TestResult.Status.FAILED.getLabel()), "failure diagnostic " + kotlin);
        click((AbstractButton) field(cases, "repeat"));
        waitRun(w);
        edt(() -> { ((JTextArea) field(cases, "expectedDetail")).setText("2"); return null; });

        click(w, "leet.moreActions");
        JMenuItem main = (JMenuItem) field(w, "mainAction");
        click(main);
        waitRun(w);
        check(edt(() -> "console".equals(field(w, "activeSideTab"))), "main opens console");
        edt(() -> { editor.setText("class Solution { broken"); return null; });
        click((AbstractButton) field(w, "runAllButton"));
        waitRun(w);
        check(edt(editor::getErrorCount) > 0, "compile diagnostics " + kotlin);
        edt(() -> { editor.setText(code); return null; });
        click((AbstractButton) field(w, "runAllButton"));
        check(!edt(main::isEnabled), "main disabled during execution");
        shortcut(w, "control F2");
        waitRun(w);
        check(edt(main::isEnabled), "main enabled after stop");

        ActivityRail rail = (ActivityRail) field(w, "activityRail");
        click((AbstractButton) field(rail, "git"));
        click(w, "action.saveVersion");
        edt(() -> { editor.setText(code + "\n// second version"); return null; });
        click(w, "action.saveVersion");
        edt(() -> { ((JList<?>) field(w, "versionsList")).setSelectedIndex(0); return null; });
        click((AbstractButton) field(w, "loadButton"));
        check(edt(editor::getText).equals(code), "load chosen version");
        click((AbstractButton) field(w, "compareButton"));
        ComparisonDialog comparison = window(ComparisonDialog.class);
        click((AbstractButton) field(comparison, "compareButton"));
        waitUntil(() -> field(comparison, "worker") == null, 120000, "compare completes");
        check(edt(() -> ((JTable) field(comparison, "table")).getRowCount()) >= 2, "comparison results");
        edt(() -> { comparison.dispose(); return null; });
        shortcut(w, "control S");
        capture(w, kotlin ? "kotlin-versions.png" : "java-versions.png");
    }

    /** Caso tipado en Kotlin y acción Generar, sobre la sesión Kotlin ya abierta. */
    private static void checkTypedAndGenerate(MainWindow w) throws Exception {
        checkTypedCase(w, "Kotlin");
        TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");

        click((AbstractButton) field(cases, "generate"));
        GeneratorDialog generator = window(GeneratorDialog.class);
        click(generator, "action.generate");
        waitUntil(() -> !generator.isShowing(), 5000, "generator closes");
        waitRun(w);
        check(edt(() -> ((JTable) field(cases, "table")).getRowCount()) > 1, "generated cases added");
    }

    /** Caso tipado en pantalla: la firma se escribe en la pestaña Firma y se valida como al ejecutar. */
    private static void checkTypedCase(MainWindow w, String language) throws Exception {
        TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");
        JPanel params = (JPanel) field(cases, "paramPanel");
        edt(() -> {
            ProblemPanel problemPanel = (ProblemPanel) field(w, "problemPanel");
            ((JTextArea) field(problemPanel, "signature")).setText("value: int\n-> int");
            problemPanel.validateDraft();
            Session owner = (Session) field(w, "session");
            cases.setSignature(owner.signature);
            TestCase typed = new TestCase("Typed case", "value = 1", "2");
            typed.data = true;
            typed.signature = owner.signature;
            cases.setState("solve", Collections.singletonList(typed));
            ((JTable) field(cases, "table")).setRowSelectionInterval(0, 0);
            return null;
        });
        waitUntil(() -> params.isShowing(), 5000, "typed parameter fields shown " + language);
        check(edt(() -> ((java.util.List<?>) field(cases, "paramFields")).size()) == 1, "one typed parameter field " + language);
        check("1".equals(edt(() -> ((JTextField) ((java.util.List<?>) field(cases, "paramFields")).get(0)).getText())), "typed field loads value " + language);
        click((AbstractButton) field(w, "runButton"));
        waitRun(w);
        check(edt(() -> ((JTextArea) field(cases, "actualDetail")).getText()).startsWith("2"), "typed case result " + language);
    }

    /** Ficha de ejemplo creada con su enunciado: se abre con él y con sus cuatro casos. */
    private static void checkSampleFicha(MainWindow w, String statementText) throws Exception {
        ProblemPanel problemPanel = (ProblemPanel) field(w, "problemPanel");
        check(edt(() -> ((JTextArea) field(problemPanel, "statement")).getText()).equals(statementText), "statement shown on open");
        check(edt(() -> ((Session) field(w, "session")).getCases().size()) == 4, "sample ficha keeps its four cases");
        TestCasesPanel cases = (TestCasesPanel) field(w, "testsPanel");
        JTable table = (JTable) field(cases, "table");
        waitUntil(() -> table.getRowCount() == 4, 5000, "four case rows shown");
        check(table.getRowCount() == 4, "four case rows shown");
    }

    /** Copiar solución: el editor completo pasa al portapapeles. Se elige con el ratón dirigido al elemento del menú. */
    private static void checkCopySolution(MainWindow w) throws Exception {
        String code = edt(() -> ((CodeEditor) field(w, "codeEditor")).getText());
        java.awt.datatransfer.Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
        clipboard.setContents(new java.awt.datatransfer.StringSelection("SENTINEL"), null);
        click(w, "leet.moreActions");
        JMenuItem copy = waitForComponent(JMenuItem.class, 5000, "elemento Copiar solución del menú",
                t -> t.isShowing() && Texts.get("leet.copy").equals(t.getText()));
        chooseMenuItemWithMouse(copy);
        Thread.sleep(300);
        if (!code.equals(clipboardText(clipboard))) {
            System.out.println("INFO el clic dirigido no copió; se usa doClick");
            click(copy);
            Thread.sleep(300);
        }
        check(code.equals(clipboardText(clipboard)), "copy solution puts the editor text in the clipboard");
        edt(() -> { MenuSelectionManager.defaultManager().clearSelectedPath(); return null; });
    }

    private static String clipboardText(java.awt.datatransfer.Clipboard clipboard) throws Exception {
        Object data = clipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor);
        return data == null ? "" : data.toString();
    }

    /** Historial de ejecuciones guardado en workspace\history.db. */
    private static void checkHistory(String sessionId) throws Exception {
        History history = History.open(Paths.get("workspace", "history.db").toAbsolutePath());
        waitUntil(() -> history.count(sessionId) > 0, 15000, "execution history recorded");
    }

    /** Ajustes y Ayuda desde su acceso; la Ayuda se elige con el ratón dirigido al elemento del menú. */
    private static void checkDialogs(MainWindow w) throws Exception {
        ActivityRail rail = (ActivityRail) field(w, "activityRail");
        click((AbstractButton) field(rail, "settings"));
        SettingsDialog settings = window(SettingsDialog.class);
        closeWindow(settings);

        click(w, "leet.moreActions");
        JMenuItem help = waitForComponent(JMenuItem.class, 5000, "elemento Ayuda del menú",
                t -> t.isShowing() && Texts.get("action.help").equals(t.getText()));
        chooseMenuItemWithMouse(help);
        Thread.sleep(500);
        if (!isWindowShowing(HelpDialog.class)) {
            System.out.println("INFO el clic dirigido no abrió la Ayuda; se usa doClick");
            click(help);
        }
        HelpDialog helpDialog = window(HelpDialog.class);
        System.out.println("INFO ruta del menú tras elegir Ayuda con el ratón: "
                + edt(() -> MenuSelectionManager.defaultManager().getSelectedPath().length));
        edt(() -> { MenuSelectionManager.defaultManager().clearSelectedPath(); return null; });
        closeWindow(helpDialog);
    }

    /** Exportar ficha: vista previa, elegir destino y comprobar que el archivo conserva el nombre. */
    private static void checkExport(MainWindow w) throws Exception {
        String sessionName = edt(() -> ((Session) field(w, "session")).getName());
        // runWorkflow deja visible Versiones; el panel Problema se muestra con su icono de explorador.
        ActivityRail rail = (ActivityRail) field(w, "activityRail");
        if (!edt(() -> find(w, Texts.get("leet.problemActions")) != null)) {
            click((AbstractButton) field(rail, "explorer"));
        }
        click(w, "leet.problemActions");
        JMenuItem export = waitForComponent(JMenuItem.class, 5000, "elemento Exportar del menú",
                t -> t.isShowing() && Texts.get("leet.export").equals(t.getText()));
        click(export);
        JOptionPane preview = waitForComponent(JOptionPane.class, 15000, "vista previa de exportación", t -> t.isShowing());
        edt(() -> { preview.setValue(JOptionPane.OK_OPTION); return null; });
        Path target = Paths.get("ficha-exportada.json").toAbsolutePath();
        chooseFile(target);
        waitUntil(() -> Files.exists(target), 15000, "export writes file");
        Session exported = ProblemFiles.importProblem(Files.readString(target));
        check(sessionName.equals(exported.getName()), "export file keeps the session name");
    }

    /** Importar ficha desde Nueva sesión, con Abrir archivo y el selector de archivos. */
    private static void checkImport() throws Exception {
        Path file = Paths.get("ficha-importada.json").toAbsolutePath();
        ProblemFiles.write(file, ProblemFiles.exportProblem(Session.createNew("Ficha importada QA", System.currentTimeMillis())));
        chooseMode("leetCard");
        SessionsDialog sessions = window(SessionsDialog.class);
        click(sessions, "action.newSession");
        ProblemDialog problem = window(ProblemDialog.class);
        click(problem, "leet.file");
        chooseFile(file);
        waitUntil(() -> "Ficha importada QA".equals(((Session) field(problem, "draft")).getName()), 15000, "import replaces the draft");
        closeWindow(problem);
        closeWindow(sessions);
    }

    /** Elige un archivo en el JFileChooser que esté abierto y confirma con su botón de aceptar. */
    private static void chooseFile(Path file) throws Exception {
        JFileChooser chooser = waitForComponent(JFileChooser.class, 15000, "selector de archivos", c -> c.isShowing());
        edt(() -> { chooser.setSelectedFile(file.toFile()); return null; });
        AtomicReference<JButton> approve = new AtomicReference<>();
        waitUntil(() -> {
            JButton button = findComponent(chooser, JButton.class, b -> b.isShowing() && isApprove(b));
            approve.set(button);
            return button != null;
        }, 5000, "botón de aceptar del selector");
        click(approve.get());
    }

    private static boolean isApprove(JButton button) {
        String text = button.getText();
        return "ApproveSelection".equals(button.getActionCommand())
                || (text != null && (text.equals(UIManager.getString("FileChooser.openButtonText"))
                || text.equals(UIManager.getString("FileChooser.saveButtonText"))));
    }

    /** Se despacha con invokeLater: el diálogo de Ayuda puede ser modal y no debe bloquear al hilo del arnés. */
    private static void chooseMenuItemWithMouse(JMenuItem item) throws Exception {
        SwingUtilities.invokeLater(() -> {
            for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
                item.dispatchEvent(new MouseEvent(item, id, System.currentTimeMillis(), 0,
                        item.getWidth() / 2, item.getHeight() / 2, 1, false, MouseEvent.BUTTON1));
            }
        });
        Thread.sleep(200);
    }

    private static boolean isWindowShowing(Class<? extends Window> type) throws Exception {
        return edt(() -> {
            for (Window w : Window.getWindows()) {
                if (type.isInstance(w) && w.isShowing()) return true;
            }
            return false;
        });
    }

    private static void closeWindow(Window w) throws Exception {
        edt(() -> { w.dispose(); return null; });
    }

    private static <T extends Component> T waitForComponent(Class<T> type, long timeout, String message, Predicate<T> test) throws Exception {
        AtomicReference<T> found = new AtomicReference<>();
        waitUntil(() -> {
            for (Window window : Window.getWindows()) {
                if (!window.isShowing()) continue;
                T component = findComponent(window, type, test);
                if (component != null) {
                    found.set(component);
                    return true;
                }
            }
            return false;
        }, timeout, message);
        return found.get();
    }

    private static <T extends Component> T findComponent(Container root, Class<T> type, Predicate<T> test) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c) && test.test(type.cast(c))) {
                return type.cast(c);
            }
            if (c instanceof Container) {
                T found = findComponent((Container) c, type, test);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void checkDesktopInput(MainWindow w) throws Exception {
        AbstractButton more = edt(() -> find(w, Texts.get("leet.moreActions")));
        edt(() -> { w.setAlwaysOnTop(true); w.toFront(); more.requestFocusInWindow(); return null; });
        try {
            waitUntil(more::isFocusOwner, 5000, "keyboard focus on actions menu");
            key(more, KeyEvent.VK_SPACE, false);
            waitUntil(() -> ((JMenuItem) field(w, "mainAction")).isShowing(), 3000, "keyboard opens menu");
            key(more, KeyEvent.VK_DOWN, true);
            check(edt(() -> MenuSelectionManager.defaultManager().getSelectedPath().length) >= 2, "arrow selects menu item");
            key(more, KeyEvent.VK_ESCAPE, true);
            waitUntil(() -> !((JMenuItem) field(w, "mainAction")).isShowing(), 3000, "Escape closes menu");
            AbstractButton results = (AbstractButton) field(w, "resultsToggle");
            boolean selected = edt(results::isSelected);
            edt(() -> {
                for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
                    results.dispatchEvent(new MouseEvent(results, id, System.currentTimeMillis(),
                            0, results.getWidth() / 2, results.getHeight() / 2, 1, false, MouseEvent.BUTTON1));
                }
                return null;
            });
            waitUntil(() -> results.isSelected() != selected, 3000, "mouse toggles output");
            click(results);
        } finally {
            edt(() -> { w.setAlwaysOnTop(false); return null; });
        }
    }

    private static void key(Component target, int code, boolean menu) throws Exception {
        edt(() -> {
            if (menu) {
                MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
                JRootPane root = SwingUtilities.getRootPane(target);
                Object binding = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(code, 0));
                check(binding != null, "menu key binding " + code);
                root.getActionMap().get(binding).actionPerformed(new ActionEvent(root, 0, binding.toString()));
                return null;
            }
            for (int id : new int[]{KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED}) {
                KeyEvent event = new KeyEvent(target, id, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
                KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(target, event);
            }
            return null;
        });
    }

    private static void checkOnliCode() throws Exception {
        Path project = Files.createDirectories(Paths.get("project").toAbsolutePath());
        Files.writeString(project.resolve("Main.java"), "class Main { public static void main(String[] args) { System.out.println(42); } }");
        Files.writeString(project.resolve("notes.md"), "# QA notes\n");
        OnliCodeState state = new OnliCodeState(Paths.get("workspace"));
        state.addRecentProject("QA", project.toString());
        state.save();
        // Reload the launcher so its project list uses the persisted recent project.
        LauncherWindow launcher = window(LauncherWindow.class);
        edt(() -> { launcher.dispose(); return null; });
        Main.main(new String[0]);
        chooseMode("onliCard");
        ProjectChooser chooser = window(ProjectChooser.class);
        click(chooser, "action.open");
        OnliCodeWindow onli = window(OnliCodeWindow.class);
        waitUntil(() -> ((CodeEditor) field(onli, "codeEditor")).getText().contains("class Main"), 15000, "OnliCode opens file");

        // US-008: sin preferencias del proyecto abre solo con Explorador y Editor, y las Notas ni se construyen.
        check(edt(() -> ((Component) field(onli, "explorer")).isShowing()), "OnliCode initial: explorer visible");
        check(edt(() -> ((Component) field(onli, "codeEditor")).isShowing()), "OnliCode initial: editor visible");
        check(field(onli, "notesPanel") == null, "OnliCode initial: notes not built");
        check(!edt(() -> ((Component) field(onli, "console")).isShowing()), "OnliCode initial: console hidden");
        for (int[] size : new int[][]{{780, 500}, {1100, 700}}) {
            edt(() -> { onli.setSize(size[0], size[1]); return null; });
            Thread.sleep(300);
            check(edt(() -> ((Component) field(onli, "explorer")).isShowing()), "OnliCode initial " + size[0] + ": explorer visible");
            listControls(onli, "onlicode-initial-" + size[0]);
            capture(onli, "onlicode-initial-" + size[0] + ".png");
        }

        // Ejecutar con la Consola oculta la muestra; ocultarla y mostrarla con Ctrl+J.
        edt(() -> { ((CodeEditor) field(onli, "codeEditor")).setText("class Main { public static void main(String[] args) { System.out.println(43); } }"); return null; });
        click((AbstractButton) field(onli, "runButton"));
        waitUntil(() -> field(onli, "activeRun") == null, 60000, "OnliCode run");
        check(Files.readString(project.resolve("Main.java")).contains("43"), "OnliCode saves edits");
        check(edt(() -> ((Component) field(onli, "console")).isShowing()), "OnliCode run shows the hidden console");
        shortcut(onli, "control J");
        check(!edt(() -> ((Component) field(onli, "console")).isShowing()), "Ctrl+J hides the console");
        shortcut(onli, "control J");
        check(edt(() -> ((Component) field(onli, "console")).isShowing()), "Ctrl+J shows the console");

        // Notas por el rail: se construyen al mostrarlas y la barra de formato empieza oculta.
        click((AbstractButton) field(onli, "notesButton"));
        waitUntil(() -> field(onli, "notesPanel") != null && ((Component) field(onli, "notesPanel")).isShowing(), 15000, "OnliCode rail shows notes");
        check(!formatBarVisible(field(onli, "notesPanel")), "OnliCode notes: format bar starts hidden");
        shortcut(onli, "control shift N");
        check(!edt(() -> ((Component) field(onli, "notesPanel")).isShowing()), "Ctrl+Shift+N hides the notes");

        // Abrir una nota desde el explorador muestra las Notas ocultas.
        Path notes = project.resolve("notes.md");
        @SuppressWarnings("unchecked")
        java.util.function.Consumer<Path> open = (java.util.function.Consumer<Path>) field(field(onli, "explorer"), "fileOpenListener");
        edt(() -> { open.accept(notes); return null; });
        waitUntil(() -> ((Component) field(onli, "notesPanel")).isShowing(), 15000, "OnliCode opening a note from the explorer shows notes");
        check(notes.equals(edt(() -> (Path) field(onli, "lastActive"))), "OnliCode remembers the note as last file");
        check(edt(() -> ((Component) field(onli, "codeEditor")).isShowing()), "OnliCode editor stays visible with a note open");

        // Explorador con Ctrl+B, sin perder el editor.
        shortcut(onli, "control B");
        check(!edt(() -> ((Component) field(onli, "explorer")).isShowing()), "Ctrl+B hides the explorer");
        shortcut(onli, "control B");
        check(edt(() -> ((Component) field(onli, "explorer")).isShowing()), "Ctrl+B shows the explorer");

        // Todo abierto: recuento y capturas a los dos tamaños.
        for (int[] size : new int[][]{{780, 500}, {1100, 700}}) {
            edt(() -> { onli.setSize(size[0], size[1]); return null; });
            Thread.sleep(300);
            for (String panel : new String[]{"explorer", "notesPanel", "console", "codeEditor"}) {
                check(edt(() -> ((Component) field(onli, panel)).isShowing()), "OnliCode all open " + size[0] + ": " + panel + " visible");
            }
            checkNotesFit(onli, "OnliCode all open " + size[0]);
            listControls(onli, "onlicode-all-" + size[0]);
            capture(onli, "onlicode-all-" + size[0] + ".png");
        }
        checkDividerDrag(onli);

        // Volver al Inicio con el botón del rail y reabrir: los paneles quedan como se cerraron.
        click(railButton(onli, Texts.get("onlicode.home")));
        window(LauncherWindow.class);
        check(edt(onli::isGoHome), "OnliCode home button returns to the launcher");
        chooseMode("onliCard");
        chooser = window(ProjectChooser.class);
        click(chooser, "action.open");
        OnliCodeWindow reopened = window(OnliCodeWindow.class);
        waitUntil(() -> ((CodeEditor) field(reopened, "codeEditor")).getText().contains("43"), 15000, "OnliCode reopens file");
        check(edt(() -> field(reopened, "notesPanel") != null && ((Component) field(reopened, "notesPanel")).isShowing()), "OnliCode reopens with notes as closed");
        check(edt(() -> ((Component) field(reopened, "console")).isShowing()), "OnliCode reopens with console as closed");
        check(edt(() -> ((Component) field(reopened, "explorer")).isShowing()), "OnliCode reopens with explorer as closed");
        capture(reopened, "onlicode-reopened.png");
        edt(() -> { reopened.dispatchEvent(new WindowEvent(reopened, WindowEvent.WINDOW_CLOSING)); return null; });
        window(ProjectChooser.class);
    }

    /** Estado inicial y todo abierto en inglés, con un estado limpio para que el proyecto empiece sin preferencias. */
    private static void checkOnliCodeEnglish() throws Exception {
        Path project = Files.createDirectories(Paths.get("project-en").toAbsolutePath());
        Files.writeString(project.resolve("Main.java"), "class Main { public static void main(String[] args) { System.out.println(42); } }");
        Files.writeString(project.resolve("notes.md"), "# QA notes\n");
        OnliCodeState state = new OnliCodeState(Paths.get("workspace-en"));
        OnliCodeWindow onli = edt(() -> {
            OnliCodeWindow w = new OnliCodeWindow(state, project);
            w.setVisible(true);
            return w;
        });
        waitUntil(() -> ((CodeEditor) field(onli, "codeEditor")).getText().contains("class Main"), 15000, "OnliCode english opens file");
        check(field(onli, "notesPanel") == null, "OnliCode english initial: notes not built");
        for (int[] size : new int[][]{{780, 500}, {1100, 700}}) {
            edt(() -> { onli.setSize(size[0], size[1]); return null; });
            Thread.sleep(300);
            listControls(onli, "onlicode-en-initial-" + size[0]);
            capture(onli, "onlicode-en-initial-" + size[0] + ".png");
        }
        shortcut(onli, "control J");
        shortcut(onli, "control shift N");
        waitUntil(() -> field(onli, "notesPanel") != null && ((Component) field(onli, "notesPanel")).isShowing(), 15000, "OnliCode english shows notes");
        for (int[] size : new int[][]{{780, 500}, {1100, 700}}) {
            edt(() -> { onli.setSize(size[0], size[1]); return null; });
            Thread.sleep(300);
            checkNotesFit(onli, "OnliCode english all open " + size[0]);
            listControls(onli, "onlicode-en-all-" + size[0]);
            capture(onli, "onlicode-en-all-" + size[0] + ".png");
        }
        edt(() -> { onli.dispose(); return null; });
    }

    /**
     * Con Explorador, Notas y Consola abiertos (también a 780×500), Notas no baja de 345 px y nada de su fila se recorta:
     * ni la pestaña, ni el «+», ni los modos. A ese tamaño medía unos 197 px y el «+» quedaba fuera de la vista.
     */
    private static void checkNotesFit(OnliCodeWindow onli, String where) throws Exception {
        Component notes = (Component) field(onli, "notesPanel");
        int width = edt(notes::getWidth);
        check(width >= 345, where + ": Notes keeps at least 345 px (" + width + ")");
        java.util.List<String> clipped = edt(() -> {
            java.util.List<String> found = new ArrayList<>();
            clippedInNotesRow((Container) notes, found);
            return found;
        });
        check(clipped.isEmpty(), where + ": the Notes row is not clipped " + clipped);
        Component strip = edt(() -> findComponent((Container) notes, Component.class,
                c -> "NotesTabs".equals(c.getClass().getSimpleName())));
        java.lang.reflect.Method add = strip.getClass().getDeclaredMethod("addButton");
        add.setAccessible(true);
        Component addButton = edt(() -> (Component) add.invoke(strip));
        check(edt(() -> addButton.isShowing() && isFullyVisible(addButton)), where + ": the new-note + button is fully visible");
    }

    /** Anota los modos y el «⋯» de la fila de Notas que no se ven enteros. */
    private static void clippedInNotesRow(Component c, java.util.List<String> found) {
        String type = c.getClass().getSimpleName();
        if (("ToggleChip".equals(type) || "OptionsButton".equals(type)) && c.isShowing() && !isFullyVisible(c)) {
            found.add(describe(c));
        }
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) clippedInNotesRow(child, found);
        }
    }

    private static boolean isFullyVisible(Component c) {
        return c instanceof JComponent && ((JComponent) c).getVisibleRect().equals(new Rectangle(0, 0, c.getWidth(), c.getHeight()));
    }

    private static boolean formatBarVisible(Object notesPanel) throws Exception {
        java.lang.reflect.Method method = notesPanel.getClass().getDeclaredMethod("formatBarVisible");
        method.setAccessible(true);
        return edt(() -> (Boolean) method.invoke(notesPanel));
    }

    private static AbstractButton railButton(Container root, String accessibleName) throws Exception {
        AbstractButton button = edt(() -> findComponent(root, AbstractButton.class,
                b -> b.isShowing() && accessibleName.equals(b.getAccessibleContext().getAccessibleName())));
        if (button == null) throw new AssertionError("Missing rail button " + accessibleName);
        return button;
    }

    /**
     * Arrastre sintético de los divisores: se despachan eventos de ratón al divisor, no al ratón real. Complementa, no
     * sustituye, la revisión manual con el ratón físico.
     */
    private static void checkDividerDrag(OnliCodeWindow onli) throws Exception {
        Object dock = field(onli, "dock");
        for (String name : new String[]{"mainSplitForTest", "editorAndBottomForTest", "bottomSplitForTest"}) {
            java.lang.reflect.Method getter = dock.getClass().getDeclaredMethod(name);
            getter.setAccessible(true);
            JSplitPane split = edt(() -> (JSplitPane) getter.invoke(dock));
            if (!edt(split::isShowing)) {
                observe("divider " + name + " not showing: skipped");
                continue;
            }
            BasicSplitPaneDivider divider = edt(() -> ((BasicSplitPaneUI) split.getUI()).getDivider());
            boolean horizontal = edt(() -> split.getOrientation() == JSplitPane.HORIZONTAL_SPLIT);
            int before = edt(split::getDividerLocation);
            int delta = 40;
            long start = System.nanoTime();
            // Como con el ratón real: cada evento llega con coordenadas relativas al divisor tal como está en ese momento.
            for (int step = 0; step <= delta; step += 10) {
                dragEvent(split, divider, horizontal, before, step, step == 0 ? MouseEvent.MOUSE_PRESSED : MouseEvent.MOUSE_DRAGGED);
            }
            dragEvent(split, divider, horizontal, before, delta, MouseEvent.MOUSE_RELEASED);
            Thread.sleep(200);
            int after = edt(split::getDividerLocation);
            observe("divider " + name + (horizontal ? " horizontal" : " vertical") + " " + before + " -> " + after
                    + " (" + ((System.nanoTime() - start) / 1_000_000) + " ms)");
            check(Math.abs(after - before - delta) <= 2, "synthetic drag moves divider " + name + " by " + delta);
        }
    }

    private static void dragEvent(JSplitPane split, BasicSplitPaneDivider divider, boolean horizontal, int origin, int step, int id) throws Exception {
        edt(() -> {
            int half = (horizontal ? divider.getWidth() : divider.getHeight()) / 2;
            int target = origin + half + step; // posición del puntero en coordenadas del JSplitPane
            int x = horizontal ? target - divider.getX() : divider.getWidth() / 2;
            int y = horizontal ? divider.getHeight() / 2 : target - divider.getY();
            int modifiers = id == MouseEvent.MOUSE_RELEASED ? 0 : InputEvent.BUTTON1_DOWN_MASK;
            divider.dispatchEvent(new MouseEvent(divider, id, System.currentTimeMillis(), modifiers, x, y, 1, false, MouseEvent.BUTTON1));
            return null;
        });
    }

    /** Controles visibles con el método de tasks/leet-inventario-validacion.md. Escribe el detalle en controls-*.txt. */
    private static int listControls(Window w, String tag) throws Exception {
        java.util.List<String> found = edt(() -> {
            java.util.List<String> list = new ArrayList<>();
            collectControls(w, list, new boolean[1]);
            return list;
        });
        Files.write(Paths.get("controls-" + tag + ".txt"), found, java.nio.charset.StandardCharsets.UTF_8);
        observe("controls " + tag + " = " + found.size());
        return found.size();
    }

    private static void collectControls(Component c, java.util.List<String> found, boolean[] tabContainer) throws Exception {
        if (!c.isShowing() || c.getWidth() <= 0 || c.getHeight() <= 0 || isClipped(c)) return;
        if (c instanceof JScrollBar || c instanceof WindowControl || c instanceof JPopupMenu) return;
        String type = c.getClass().getSimpleName();
        if (c instanceof JTabbedPane || "NotesTabs".equals(type)) {
            if (!tabContainer[0]) {
                tabContainer[0] = true;
                found.add(describe(c));
            }
            if ("NotesTabs".equals(type)) {
                java.lang.reflect.Method add = c.getClass().getDeclaredMethod("addButton");
                add.setAccessible(true);
                Component addButton = (Component) add.invoke(c);
                if (addButton.isShowing() && !isClipped(addButton)) found.add(describe(addButton));
            }
            return;
        }
        if (c instanceof AbstractButton || c instanceof JComboBox || c instanceof JTable || c instanceof JList
                || c instanceof JTree || c instanceof JSpinner) {
            found.add(describe(c));
            return;
        }
        if (c instanceof JTextComponent) {
            JTextComponent text = (JTextComponent) c;
            if (text.isEditable() && text.isEnabled()) found.add(describe(c));
            return;
        }
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) collectControls(child, found, tabContainer);
        }
    }

    /** Un componente de Swing con área visible vacía está recortado por un scroll o por su contenedor. */
    private static boolean isClipped(Component c) {
        return c instanceof JComponent && ((JComponent) c).getVisibleRect().isEmpty();
    }

    private static String describe(Component c) {
        String text = c instanceof AbstractButton ? ((AbstractButton) c).getText() : null;
        if ((text == null || text.isEmpty()) && c instanceof JComponent) text = ((JComponent) c).getToolTipText();
        if (text == null || text.isEmpty()) text = c.getAccessibleContext() == null ? null : c.getAccessibleContext().getAccessibleName();
        Point origin = SwingUtilities.convertPoint(c, 0, 0, SwingUtilities.getWindowAncestor(c));
        return c.getClass().getSimpleName() + " [" + (text == null ? "" : text.replace('\n', ' ')) + "] @"
                + origin.x + "," + origin.y + " " + c.getWidth() + "x" + c.getHeight();
    }

    /** Componentes visibles cuyo texto contiene {@code needle}: etiquetas, botones y cuadros de texto. */
    private static java.util.List<String> occurrences(Window w, String needle) throws Exception {
        return edt(() -> {
            java.util.List<String> hits = new ArrayList<>();
            scanText(w, needle, hits);
            return hits;
        });
    }

    private static void scanText(Component c, String needle, java.util.List<String> hits) {
        if (!c.isShowing()) return;
        String text = null;
        if (c instanceof JLabel) text = ((JLabel) c).getText();
        else if (c instanceof AbstractButton) text = ((AbstractButton) c).getText();
        else if (c instanceof JTextComponent) text = ((JTextComponent) c).getText();
        if (text != null && text.contains(needle)) hits.add(c.getClass().getSimpleName());
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) scanText(child, needle, hits);
        }
    }

    private static void observe(String message) {
        observations.add(message);
        System.out.println("OBS " + message);
    }

    private static void waitRun(MainWindow w) throws Exception {
        waitUntil(() -> field(w, "activeRun") == null, 90000, "execution completes");
        Thread.sleep(150);
    }

    private static void shortcut(JFrame w, String key) throws Exception {
        edt(() -> {
            Object name = w.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(key));
            check(name != null, "shortcut " + key);
            w.getRootPane().getActionMap().get(name).actionPerformed(new ActionEvent(w, 0, key));
            return null;
        });
    }

    private static void click(Container root, String key) throws Exception {
        AbstractButton button = edt(() -> find(root, Texts.get(key)));
        if (button == null) throw new AssertionError("Missing button " + key);
        click(button);
    }

    private static AbstractButton find(Container root, String text) {
        for (Component c : root.getComponents()) {
            if (!c.isShowing()) continue;
            if (c instanceof AbstractButton && text.equals(((AbstractButton)c).getText())) return (AbstractButton)c;
            if (c instanceof Container) {
                AbstractButton result = find((Container)c, text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void click(AbstractButton button) throws Exception {
        check(edt(button::isEnabled), "enabled " + edt(button::getText));
        SwingUtilities.invokeLater(button::doClick);
        Thread.sleep(200);
    }

    private static <T extends Window> T window(Class<T> type) throws Exception {
        AtomicReference<T> found = new AtomicReference<>();
        waitUntil(() -> {
            for (Window w : Window.getWindows()) if (type.isInstance(w) && w.isShowing()) { found.set(type.cast(w)); return true; }
            return false;
        }, 15000, "window " + type.getSimpleName());
        return found.get();
    }

    private static void waitUntil(Callable<Boolean> condition, long timeout, String message) throws Exception {
        long deadline = System.currentTimeMillis() + timeout;
        while (!edt(condition)) {
            if (System.currentTimeMillis() > deadline) throw new AssertionError(message);
            Thread.sleep(100);
        }
        check(true, message);
    }

    private static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        java.util.concurrent.FutureTask<T> result = new java.util.concurrent.FutureTask<>(task);
        SwingUtilities.invokeAndWait(result);
        return result.get();
    }

    private static void capture(Window w, String name) throws Exception {
        edt(() -> {
            BufferedImage image = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            w.printAll(g);
            g.dispose();
            ImageIO.write(image, "png", Paths.get(name).toFile());
            return null;
        });
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
        System.out.println("OK " + message);
    }
}
