package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.Config;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Path;

public final class SettingsDialog extends JDialog {

    private static final String[] LANGUAGE_CODES = {"es", "en"};
    private static final String[] LANGUAGE_NAMES = {"Español", "English"};

    private final Config config;
    private final JComboBox<String> languageBox = new JComboBox<>(LANGUAGE_NAMES);
    private final JComboBox<String> themeBox;
    private final JSpinner fontSizeSpinner;
    private final JSpinner tabSizeSpinner;
    private final JComboBox<String> wordWrapBox;
    private final DefaultListModel<String> jdkListModel = new DefaultListModel<>();
    private boolean changed;

    private SettingsDialog(Frame owner, Config config) {
        super(owner, Texts.get("settings.header"), true);
        this.config = config;
        setUndecorated(true);

        themeBox = new JComboBox<>(new String[]{
                Texts.get("settings.themeDark"), Texts.get("settings.themeLight")});
        fontSizeSpinner = new JSpinner(new SpinnerNumberModel(
                config.getEditorFontSize(), 8, 32, 1));
        tabSizeSpinner = new JSpinner(new SpinnerNumberModel(
                config.getTabSize(), 2, 8, 1));
        wordWrapBox = new JComboBox<>(new String[]{
                Texts.get("settings.wordWrapOff"), Texts.get("settings.wordWrapOn")});

        // ── Header with close button on the right ──
        JPanel header = Dialogs.header(this, Texts.get("settings.header"), this::closeAndSave);

        // ── Scrollable content ──
        JPanel sections = new JPanel();
        sections.setLayout(new BoxLayout(sections, BoxLayout.Y_AXIS));
        sections.setBackground(Theme.BACKGROUND);
        sections.setBorder(BorderFactory.createEmptyBorder(12, 18, 8, 18));

        sections.add(buildGeneralSection());
        sections.add(Box.createVerticalStrut(16));
        sections.add(buildEditorSection());
        sections.add(Box.createVerticalStrut(16));
        sections.add(buildJdkSection());
        sections.add(Box.createVerticalStrut(16));
        sections.add(buildShortcutsSection());

        JScrollPane scroll = new JScrollPane(sections);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        // ── Footer ──
        ActionButton privacy = new ActionButton(Texts.get("settings.viewPrivacy"), ActionButton.Style.GHOST);
        privacy.addActionListener(e -> PrivacyDialog.show(owner));
        ActionButton help = new ActionButton(Texts.get("action.help"), ActionButton.Style.GHOST);
        help.setToolTipText(Texts.get("tooltip.help"));
        help.addActionListener(e -> HelpDialog.show(owner));
        JPanel leftButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftButtons.setOpaque(false);
        leftButtons.add(help);
        leftButtons.add(privacy);
        ActionButton close = new ActionButton(Texts.get("privacy.close"), ActionButton.Style.PRIMARY);
        close.addActionListener(e -> closeAndSave());
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.BACKGROUND);
        footer.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        footer.add(leftButtons, BorderLayout.WEST);
        footer.add(close, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(header, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);
        Dialogs.onKey(getRootPane(), javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW, "ESCAPE", this::closeAndSave);
        setMinimumSize(new Dimension(560, 520));
        setSize(580, 600);
        setLocationRelativeTo(owner);
    }

    public static boolean show(Frame owner, Config config) {
        SettingsDialog dialog = new SettingsDialog(owner, config);
        dialog.setVisible(true);
        return dialog.changed;
    }

    // ── General section: language + theme ──

    private JPanel buildGeneralSection() {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setBackground(Theme.SURFACE);
        section.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        section.setAlignmentX(0f);

        section.add(sectionLabel(Texts.get("settings.general")));
        section.add(Box.createVerticalStrut(8));

        section.add(settingRow(Texts.get("settings.language"), languageBox));
        styleCombo(languageBox);
        languageBox.setSelectedIndex("en".equals(config.getLanguage()) ? 1 : 0);
        languageBox.getAccessibleContext().setAccessibleName(Texts.get("settings.language"));
        JLabel langNote = note(Texts.get("settings.languageNote"));
        section.add(langNote);
        section.add(Box.createVerticalStrut(8));

        section.add(settingRow(Texts.get("settings.theme"), themeBox));
        styleCombo(themeBox);
        themeBox.setSelectedIndex("light".equals(config.getTheme()) ? 1 : 0);
        JLabel themeNote = note(Texts.get("settings.themeNote"));
        section.add(themeNote);

        return section;
    }

    // ── Editor section: font size, tab size, word wrap ──

    private JPanel buildEditorSection() {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setBackground(Theme.SURFACE);
        section.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        section.setAlignmentX(0f);

        section.add(sectionLabel(Texts.get("settings.editor")));
        section.add(Box.createVerticalStrut(8));

        styleSpinner(fontSizeSpinner);
        section.add(settingRow(Texts.get("settings.fontSize"), fontSizeSpinner));
        section.add(Box.createVerticalStrut(6));

        styleSpinner(tabSizeSpinner);
        section.add(settingRow(Texts.get("settings.tabSize"), tabSizeSpinner));
        section.add(Box.createVerticalStrut(6));

        styleCombo(wordWrapBox);
        wordWrapBox.setSelectedIndex(config.isWordWrap() ? 1 : 0);
        section.add(settingRow(Texts.get("settings.wordWrap"), wordWrapBox));

        return section;
    }

    // ── JDK section: list of folders + add/remove ──

    private JPanel buildJdkSection() {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setBackground(Theme.SURFACE);
        section.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        section.setAlignmentX(0f);

        section.add(sectionLabel(Texts.get("settings.jdk")));
        section.add(Box.createVerticalStrut(8));

        refreshJdkList();
        JList<String> jdkList = new JList<>(jdkListModel);
        jdkList.setBackground(Theme.SURFACE);
        jdkList.setForeground(Theme.TEXT);
        jdkList.setSelectionBackground(Theme.SELECTION);
        jdkList.setSelectionForeground(Theme.TEXT);
        jdkList.setFont(Theme.UI_SMALL);
        jdkList.setVisibleRowCount(3);

        JScrollPane listScroll = new NestedScrollPane(jdkList);
        listScroll.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        listScroll.setPreferredSize(new Dimension(500, 72));
        listScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 72));
        listScroll.setAlignmentX(0f);
        section.add(listScroll);
        section.add(Box.createVerticalStrut(4));

        ActionButton addJdk = new ActionButton(Texts.get("settings.addJdk"), ActionButton.Style.GHOST);
        ActionButton removeJdk = new ActionButton(Texts.get("settings.removeJdk"), ActionButton.Style.GHOST);
        addJdk.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(Texts.get("chooser.jdkTitle"));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                config.addJdkFolder(chooser.getSelectedFile().toPath());
                refreshJdkList();
            }
        });
        // Sin carpetas la lista muestra un aviso, que no se puede quitar.
        removeJdk.setEnabled(false);
        jdkList.addListSelectionListener(e -> removeJdk.setEnabled(
                jdkList.getSelectedIndex() >= 0 && !config.getExtraJdkFolders().isEmpty()));
        removeJdk.addActionListener(e -> {
            int idx = jdkList.getSelectedIndex();
            if (idx >= 0 && idx < config.getExtraJdkFolders().size()) {
                config.removeJdkFolder(config.getExtraJdkFolders().get(idx));
                refreshJdkList();
            }
        });

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(0f);
        buttons.add(addJdk);
        buttons.add(removeJdk);
        section.add(buttons);

        JLabel jdkNote = note(Texts.get("settings.jdkNote"));
        section.add(jdkNote);

        return section;
    }

    private void refreshJdkList() {
        jdkListModel.clear();
        java.util.List<Path> folders = config.getExtraJdkFolders();
        if (folders.isEmpty()) {
            jdkListModel.addElement(Texts.get("settings.noJdk"));
        } else {
            for (Path p : folders) {
                jdkListModel.addElement(p.toString());
            }
        }
    }

    // ── Shortcuts section ──

    private JPanel buildShortcutsSection() {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setBackground(Theme.SURFACE);
        section.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        section.setAlignmentX(0f);

        section.add(sectionLabel(Texts.get("settings.shortcuts")));
        section.add(Box.createVerticalStrut(8));

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setOpaque(false);
        grid.setAlignmentX(0f);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 0, 3, 14);
        c.anchor = GridBagConstraints.WEST;
        addShortcut(grid, c, 0, "Ctrl+Enter", Texts.get("shortcut.run"));
        addShortcut(grid, c, 1, "Ctrl+Shift+Enter", Texts.get("shortcut.runAll"));
        addShortcut(grid, c, 2, "Ctrl+F2", Texts.get("shortcut.stop"));
        addShortcut(grid, c, 3, "Ctrl+S", Texts.get("shortcut.save"));
        addShortcut(grid, c, 4, "Ctrl+F", Texts.get("shortcut.find"));
        addShortcut(grid, c, 5, "Ctrl+L", Texts.get("shortcut.clear"));
        addShortcut(grid, c, 6, "Ctrl+Shift+C", Texts.get("shortcut.compare"));
        addShortcut(grid, c, 7, "Ctrl+V · Ctrl+Z · Ctrl+Y", Texts.get("shortcut.editor"));
        addShortcut(grid, c, 8, "Tab · Enter", Texts.get("shortcut.indent"));
        addShortcut(grid, c, 9, "Tab · Shift+Tab", Texts.get("shortcut.focus"));
        addShortcut(grid, c, 10, "Enter · Espacio", Texts.get("shortcut.press"));
        addShortcut(grid, c, 11, "F1", Texts.get("shortcut.help"));
        int row = 12;
        for (PanelShortcuts.Binding binding : PanelShortcuts.bindings()) {
            addShortcut(grid, c, row++, binding.label, binding.description());
        }

        JPanel gridWrap = new JPanel(new BorderLayout());
        gridWrap.setOpaque(false);
        gridWrap.setAlignmentX(0f);
        gridWrap.add(grid, BorderLayout.WEST);
        section.add(gridWrap);

        return section;
    }

    // ── Save and close ──

    private void closeAndSave() {
        String code = LANGUAGE_CODES[languageBox.getSelectedIndex()];
        if (!code.equals(config.getLanguage())) {
            config.setLanguage(code);
            changed = true;
        }
        String theme = themeBox.getSelectedIndex() == 1 ? "light" : "dark";
        if (!theme.equals(config.getTheme())) {
            config.setTheme(theme);
            changed = true;
        }
        int fontSize = (Integer) fontSizeSpinner.getValue();
        if (fontSize != config.getEditorFontSize()) {
            config.setEditorFontSize(fontSize);
            changed = true;
        }
        int tabSize = (Integer) tabSizeSpinner.getValue();
        if (tabSize != config.getTabSize()) {
            config.setTabSize(tabSize);
            changed = true;
        }
        boolean wrap = wordWrapBox.getSelectedIndex() == 1;
        if (wrap != config.isWordWrap()) {
            config.setWordWrap(wrap);
            changed = true;
        }
        dispose();
    }

    // ── UI helpers ──

    private static JPanel settingRow(String labelText, javax.swing.JComponent control) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(0f);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        JLabel label = new JLabel(labelText);
        label.setFont(Theme.UI_FONT);
        label.setForeground(Theme.TEXT);
        label.setPreferredSize(new Dimension(180, 32));
        row.add(label, BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    private static JLabel sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.UI_HEADER);
        l.setForeground(Theme.ACCENT_TEXT);
        l.setAlignmentX(0f);
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
        return l;
    }

    private static JLabel note(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.UI_SMALL);
        l.setForeground(Theme.TEXT_MUTED);
        l.setAlignmentX(0f);
        l.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        return l;
    }

    private static void styleCombo(JComboBox<?> box) {
        box.setFont(Theme.UI_FONT);
        box.setBackground(Theme.SURFACE_HIGH);
        box.setForeground(Theme.TEXT);
        box.setPreferredSize(new Dimension(200, 32));
        box.setMaximumSize(new Dimension(200, 32));
    }

    private static void styleSpinner(JSpinner spinner) {
        spinner.setFont(Theme.MONO);
        spinner.setPreferredSize(new Dimension(80, 32));
        spinner.setMaximumSize(new Dimension(80, 32));
        spinner.getEditor().getComponent(0).setBackground(Theme.SURFACE_HIGH);
        spinner.getEditor().getComponent(0).setForeground(Theme.TEXT);
    }

    private static void addShortcut(JPanel panel, GridBagConstraints c, int row, String keys, String action) {
        c.gridy = row;
        c.gridx = 0;
        JLabel k = new JLabel(keys);
        k.setFont(Theme.MONO);
        k.setForeground(Theme.ACCENT_TEXT);
        panel.add(k, c);
        c.gridx = 1;
        JLabel a = new JLabel(action, SwingConstants.LEFT);
        a.setFont(Theme.UI_SMALL);
        a.setForeground(Theme.TEXT);
        panel.add(a, c);
    }
}
