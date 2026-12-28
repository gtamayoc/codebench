package codebench.ui;

import codebench.engine.CaseGenerator;
import codebench.engine.VersionComparator;
import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Diálogo modal para generar casos de prueba: semilla, cantidad, límites, tipos de array y la versión
 * que calcula el resultado esperado. Devuelve null si el usuario cancela.
 */
public final class GeneratorDialog extends JDialog {

    /** Lo que eligió el usuario: parámetros de generación y la versión de referencia. */
    public static final class Choice {
        final CaseGenerator.Settings settings;
        final VersionComparator.Candidate reference;

        Choice(CaseGenerator.Settings settings, VersionComparator.Candidate reference) {
            this.settings = settings;
            this.reference = reference;
        }
    }

    private final List<VersionComparator.Candidate> references;
    private final JTextField seedField = new JTextField(14);
    private final JSpinner countSpinner = spinner(6, 1, CaseGenerator.MAX_COUNT);
    private final JSpinner minSizeSpinner = spinner(2, 1, CaseGenerator.MAX_SIZE);
    private final JSpinner maxSizeSpinner = spinner(20, 1, CaseGenerator.MAX_SIZE);
    private final JSpinner minValueSpinner = spinner(-1_000_000, -CaseGenerator.MAX_ABS_VALUE, CaseGenerator.MAX_ABS_VALUE);
    private final JSpinner maxValueSpinner = spinner(1_000_000, -CaseGenerator.MAX_ABS_VALUE, CaseGenerator.MAX_ABS_VALUE);
    private final EnumMap<CaseGenerator.Kind, JCheckBox> kindChecks = new EnumMap<>(CaseGenerator.Kind.class);
    private final JComboBox<String> referenceBox = new JComboBox<>();
    private final JLabel error = new JLabel(" ");
    private Choice result;

    private GeneratorDialog(Frame owner, List<VersionComparator.Candidate> references, long defaultSeed) {
        super(owner, Texts.get("gen.title"), true);
        this.references = references;
        setUndecorated(true);

        JPanel header = Dialogs.header(this, Texts.get("gen.title"), this::cancel);

        // Semilla: se puede escribir una anterior para reproducir un caso.
        styleField(seedField);
        seedField.setText(String.valueOf(defaultSeed));
        seedField.getAccessibleContext().setAccessibleName(Texts.get("gen.seed"));
        ActionButton newSeed = new ActionButton(Texts.get("gen.newSeed"), ActionButton.Style.GHOST);
        newSeed.addActionListener(e -> seedField.setText(String.valueOf(randomSeed())));
        JPanel seedRow = new JPanel(new BorderLayout(8, 0));
        seedRow.setOpaque(false);
        seedRow.add(seedField, BorderLayout.CENTER);
        seedRow.add(newSeed, BorderLayout.EAST);

        // Límites: pares mínimo y máximo.
        JPanel countRow = rowOf(countSpinner);
        JPanel sizeRow = rangeRow(minSizeSpinner, maxSizeSpinner);
        JPanel valueRow = rangeRow(minValueSpinner, maxValueSpinner);

        // Tipos de array: casillas en dos columnas.
        JPanel kinds = new JPanel(new GridLayout(3, 2, 14, 8));
        kinds.setOpaque(false);
        for (CaseGenerator.Kind kind : CaseGenerator.Kind.values()) {
            JCheckBox box = new JCheckBox(kind.label(), true);
            styleCheck(box);
            kindChecks.put(kind, box);
            kinds.add(box);
        }

        // Referencia: la versión que calcula el resultado esperado.
        styleCombo(referenceBox);
        for (VersionComparator.Candidate c : references) {
            referenceBox.addItem(c.getName());
        }
        referenceBox.getAccessibleContext().setAccessibleName(Texts.get("gen.reference"));
        JLabel hint = new JLabel(Texts.get("gen.referenceHint"));
        hint.setFont(Theme.UI_SMALL);
        hint.setForeground(Theme.TEXT_MUTED);
        JPanel referenceRow = new JPanel(new BorderLayout(0, 4));
        referenceRow.setOpaque(false);
        referenceRow.add(referenceBox, BorderLayout.NORTH);
        referenceRow.add(hint, BorderLayout.SOUTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 0, 5, 14);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        addField(form, c, Texts.get("gen.seed"), seedRow);
        addField(form, c, Texts.get("gen.count"), countRow);
        addField(form, c, Texts.get("gen.size"), sizeRow);
        addField(form, c, Texts.get("gen.value"), valueRow);
        addField(form, c, Texts.get("gen.kinds"), kinds);
        addField(form, c, Texts.get("gen.reference"), referenceRow);

        error.setFont(Theme.UI_SMALL);
        error.setForeground(Theme.ERROR_TEXT);
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setBackground(Theme.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(16, 18, 8, 18));
        body.add(form, BorderLayout.NORTH);
        body.add(error, BorderLayout.CENTER);

        ActionButton cancelButton = new ActionButton(Texts.get("action.cancel"), ActionButton.Style.GHOST);
        cancelButton.addActionListener(e -> cancel());
        ActionButton generateButton = new ActionButton(Texts.get("action.generate"), ActionButton.Style.PRIMARY);
        generateButton.addActionListener(e -> generate());
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.BACKGROUND);
        footer.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        footer.add(cancelButton, BorderLayout.WEST);
        footer.add(generateButton, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(header, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        // Escape cierra el diálogo sin generar.
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "cb-cancel");
        getRootPane().getActionMap().put("cb-cancel", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancel();
            }
        });
    }

    /**
     * Muestra el diálogo y espera. Devuelve la elección del usuario, o null si cancela.
     *
     * @param references   versiones que pueden servir de referencia (la primera se elige por defecto)
     * @param defaultSeed  semilla que aparece al abrir
     */
    public static Choice show(Frame owner, List<VersionComparator.Candidate> references, long defaultSeed) {
        GeneratorDialog dialog = new GeneratorDialog(owner, references, defaultSeed);
        dialog.pack();
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return dialog.result;
    }

    /** Semilla nueva: entero de 1 a 999999, corta para leerla y escribirla. */
    public static long randomSeed() {
        return ThreadLocalRandom.current().nextLong(1, 1_000_000);
    }

    private void generate() {
        int count = (Integer) countSpinner.getValue();
        int minSize = (Integer) minSizeSpinner.getValue();
        int maxSize = (Integer) maxSizeSpinner.getValue();
        int minValue = (Integer) minValueSpinner.getValue();
        int maxValue = (Integer) maxValueSpinner.getValue();
        long seed;
        try {
            seed = Long.parseLong(seedField.getText().trim());
        } catch (NumberFormatException e) {
            showError("gen.error.seed");
            return;
        }
        Set<CaseGenerator.Kind> kinds = EnumSet.noneOf(CaseGenerator.Kind.class);
        for (CaseGenerator.Kind kind : CaseGenerator.Kind.values()) {
            if (kindChecks.get(kind).isSelected()) {
                kinds.add(kind);
            }
        }
        String problem = CaseGenerator.validate(count, minSize, maxSize, minValue, maxValue, kinds);
        if (problem != null) {
            showError(problem);
            return;
        }
        int index = referenceBox.getSelectedIndex();
        if (index < 0 || index >= references.size()) {
            showError("gen.error.kinds");
            return;
        }
        CaseGenerator.Settings settings = new CaseGenerator.Settings(seed, count, minSize, maxSize,
                minValue, maxValue, kinds);
        result = new Choice(settings, references.get(index));
        dispose();
    }

    private void showError(String key) {
        error.setText(Texts.get(key));
    }

    private void cancel() {
        result = null;
        dispose();
    }

    private static void addField(JPanel form, GridBagConstraints c, String label, Component field) {
        JLabel l = new JLabel(label);
        l.setFont(Theme.UI_SMALL);
        l.setForeground(Theme.TEXT_MUTED);
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, c);
        c.gridy++;
    }

    private static JPanel rowOf(Component field) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.add(field);
        return row;
    }

    /** Dos campos con su etiqueta corta: Mínimo y Máximo. */
    private static JPanel rangeRow(JSpinner min, JSpinner max) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setOpaque(false);
        row.add(miniLabel(Texts.get("gen.min")));
        row.add(min);
        row.add(miniLabel(Texts.get("gen.max")));
        row.add(max);
        return row;
    }

    private static JLabel miniLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.UI_SMALL);
        l.setForeground(Theme.TEXT_MUTED);
        return l;
    }

    private static JSpinner spinner(int value, int min, int max) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(value, min, max, 1));
        styleField(((JSpinner.DefaultEditor) s.getEditor()).getTextField());
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField().setColumns(11);
        return s;
    }

    private static void styleField(JTextField field) {
        field.setFont(Theme.MONO);
        field.setBackground(Theme.SURFACE_HIGH);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.ACCENT);
        FocusRing.onField(field, 4, 7, 4, 7);
    }

    private static void styleCombo(JComboBox<String> box) {
        box.setFont(Theme.UI_SMALL);
        box.setBackground(Theme.SURFACE_HIGH);
        box.setForeground(Theme.TEXT);
    }

    private static void styleCheck(JCheckBox box) {
        box.setFont(Theme.UI_SMALL);
        box.setForeground(Theme.TEXT);
        box.setOpaque(false);
        box.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }
}
