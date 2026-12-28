package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.AppLog;
import codebench.storage.FileNames;
import codebench.storage.OnliCodeState;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class ProjectChooser extends JDialog {

    private static final Path PROJECTS_ROOT = Paths.get("workspace", "onlicode-projects");

    private final ChoiceList<OnliCodeState.RecentProject> recentList;
    private final JLabel problem = new JLabel(" ");
    private Path chosenPath;

    private ProjectChooser(Frame owner, OnliCodeState state) {
        super(owner, Texts.get("onlicode.title"), true);
        setUndecorated(true);

        DefaultListModel<OnliCodeState.RecentProject> model = new DefaultListModel<>();
        if (state != null) {
            for (OnliCodeState.RecentProject rp : state.getRecentProjects()) {
                if (Files.isDirectory(Paths.get(rp.path))) {
                    model.addElement(rp);
                }
            }
        }
        recentList = new ChoiceList<>(model, Texts.get("onlicode.noRecent"),
                OnliCodeState.RecentProject::getName, OnliCodeState.RecentProject::getPath, this::openRecent);

        JScrollPane scroll = new JScrollPane(recentList);
        scroll.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        scroll.getViewport().setBackground(Theme.SURFACE);

        // Con proyectos recientes lo habitual es abrir uno; sin ellos, crear el primero.
        boolean any = !model.isEmpty();
        ActionButton openFolder = new ActionButton(Texts.get("onlicode.openFolder"), ActionButton.Style.GHOST);
        ActionButton create = new ActionButton(Texts.get("onlicode.newProject"),
                any ? ActionButton.Style.GHOST : ActionButton.Style.PRIMARY);
        ActionButton open = new ActionButton(Texts.get("action.open"), ActionButton.Style.PRIMARY);
        openFolder.addActionListener(e -> openExistingFolder());
        create.addActionListener(e -> createNewProject());
        open.addActionListener(e -> openRecent());
        recentList.addListSelectionListener(e -> open.setEnabled(recentList.getSelectedValue() != null));

        problem.setFont(Theme.UI_SMALL);
        problem.setForeground(Theme.ERROR_TEXT);
        problem.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(openFolder);
        actions.add(create);
        if (any) {
            actions.add(open);
        }
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 4));
        footer.add(problem, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        root.add(Dialogs.header(this, Texts.get("onlicode.recentProjects")), BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        Dialogs.closeOnEscape(this);
        recentList.setSelectedIndex(any ? 0 : -1);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                (any ? recentList : create).requestFocusInWindow();
            }
        });

        setMinimumSize(new Dimension(480, 360));
        setSize(520, 400);
        setLocationRelativeTo(owner);
    }

    public static Path choose(Frame owner, OnliCodeState state) {
        ProjectChooser dialog = new ProjectChooser(owner, state);
        dialog.setVisible(true);
        return dialog.chosenPath;
    }

    private void openRecent() {
        OnliCodeState.RecentProject selected = recentList.getSelectedValue();
        if (selected == null) {
            return;
        }
        Path path = Paths.get(selected.path);
        if (!Files.isDirectory(path)) {
            showProblem(Texts.get("onlicode.projectMissing"));
            return;
        }
        chosenPath = path;
        dispose();
    }

    private void createNewProject() {
        String name = Prompt.ask(this, Texts.get("onlicode.newProject"), Texts.get("onlicode.projectName"), "",
                Texts.get("action.create"), FileNames::problemWithPath);
        if (name == null) {
            return;
        }
        Path dir = PROJECTS_ROOT.resolve(name);
        try {
            Files.createDirectories(dir);
            Path main = dir.resolve("Main.java");
            if (!Files.exists(main)) {
                Files.write(main, ("public class Main {\n    public static void main(String[] args) {\n"
                        + "        System.out.println(\"Hello, World!\");\n    }\n}\n").getBytes(StandardCharsets.UTF_8));
            }
            chosenPath = dir;
            dispose();
        } catch (IOException e) {
            AppLog.error("No se pudo crear el proyecto " + dir, e);
            showProblem(Texts.get("onlicode.projectCreateFailed"));
        }
    }

    private void openExistingFolder() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(Texts.get("onlicode.openFolder"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            chosenPath = fc.getSelectedFile().toPath();
            dispose();
        }
    }

    private void showProblem(String message) {
        problem.setText(message);
        problem.setToolTipText(message);
    }
}
