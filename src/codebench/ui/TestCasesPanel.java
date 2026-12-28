package codebench.ui;

import codebench.i18n.Texts;
import codebench.engine.TestCase;
import codebench.engine.TestResult;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tabla de casos de prueba: nombre, entrada, esperado (editables) y, tras ejecutar,
 * obtenido y estado. Incluye el nombre del método a probar.
 */
public final class TestCasesPanel extends JPanel {

    private static final int COL_INDEX = 0;
    private static final int COL_NAME = 1;
    private static final int COL_INPUT = 2;
    private static final int COL_EXPECTED = 3;
    private static final int COL_ACTUAL = 4;
    private static final int COL_STATUS = 5;

    private final JTextField methodField = new JTextField("canMakeArithmeticProgression");
    private final CaseModel model = new CaseModel();
    private final JTable table = new EmptyAwareTable(model);
    private final List<Runnable> changeListeners = new ArrayList<>();
    private final ActionButton generate = new ActionButton(Texts.get("action.generate"), ActionButton.Style.GHOST);
    /** Filas que se están probando. Los resultados van a estas filas aunque se añadan o quiten otras. */
    private List<Row> runRows = new ArrayList<>();
    /** Lo que hace el botón Generar; lo fija la ventana principal, que conoce la referencia y el entorno. */
    private Runnable generateAction = () -> { };
    private Runnable selectionChanged = () -> {};
    private Runnable methodChanged = () -> { };
    private final JPanel paramPanel = new JPanel(new java.awt.GridLayout(0, 2, 4, 4));
    private final List<JTextField> paramFields = new ArrayList<>();
    private Row shownRow;
    private codebench.engine.ProblemSignature shownSignature;
    private boolean shownTyped;
    private final javax.swing.JTextArea inputDetail = new javax.swing.JTextArea(3, 24);
    private final javax.swing.JTextArea expectedDetail = new javax.swing.JTextArea(2, 24);
    private final javax.swing.JTextArea actualDetail = new javax.swing.JTextArea(3, 24);
    private final javax.swing.JCheckBox dataMode = new javax.swing.JCheckBox(Texts.get("leet.data"));
    private final javax.swing.JCheckBox exampleMode = new javax.swing.JCheckBox(Texts.get("leet.example"));
    private final JLabel detailStatus = new JLabel();
    private final javax.swing.JCheckBox foldDetail = new javax.swing.JCheckBox(Texts.get("leet.detail"), true);
    private final ActionButton repeat = new ActionButton(Texts.get("tests.repeat"), ActionButton.Style.GHOST);
    private javax.swing.JComponent detailPanel;
    private Runnable repeatAction = () -> { };
    private boolean busy;
    private final List<TestCase> runInputs = new ArrayList<>();
    private final List<Long> runRevisions = new ArrayList<>();
    private boolean showingDetail;
    private codebench.engine.ProblemSignature signature;

    public TestCasesPanel() {
        super(new BorderLayout(0, 8));
        setOpaque(false);

        methodField.setFont(Theme.MONO);
        methodField.setBackground(Theme.SURFACE_HIGH);
        methodField.setForeground(Theme.TEXT);
        methodField.setCaretColor(Theme.ACCENT);
        FocusRing.onField(methodField, 4, 7, 4, 7);
        methodField.getAccessibleContext().setAccessibleName(Texts.get("label.method"));
        methodField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { methodChanged.run(); }
            public void removeUpdate(DocumentEvent e) { methodChanged.run(); }
            public void changedUpdate(DocumentEvent e) { methodChanged.run(); }
        });

        JPanel methodRow = new JPanel(new BorderLayout(8, 0));
        methodRow.setOpaque(false);
        methodRow.add(label(Texts.get("label.method"), Theme.UI_SMALL, Theme.TEXT_MUTED), BorderLayout.WEST);
        methodRow.add(methodField, BorderLayout.CENTER);

        ActionButton add = new ActionButton(Texts.get("action.add"), ActionButton.Style.GHOST);
        ActionButton remove = new ActionButton(Texts.get("action.delete"), ActionButton.Style.GHOST);
        generate.setToolTipText(Texts.get("tooltip.generate"));
        remove.setToolTipText(Texts.get("tooltip.removeCase"));
        remove.setEnabled(false);
        add.addActionListener(e -> addCaseAndEdit());
        remove.addActionListener(e -> removeSelected());
        generate.addActionListener(e -> generateAction.run());
        table.getSelectionModel().addListSelectionListener(e -> remove.setEnabled(table.getSelectedRowCount() > 0));
        Dialogs.onKey(table, JComponent.WHEN_FOCUSED, "DELETE", this::removeSelected);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(remove);
        buttons.add(generate);
        buttons.add(add);

        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(methodRow, BorderLayout.CENTER);
        top.add(buttons, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        configureTable();
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.getViewport().setOpaque(true);
        add(scroll, BorderLayout.CENTER);
        JPanel details = new JPanel(new java.awt.GridLayout(1, 3, 8, 0));
        details.add(detailField(Texts.get("col.input"), inputDetail));
        details.add(detailField(Texts.get("col.expected"), expectedDetail));
        details.add(detailField(Texts.get("col.actual"), actualDetail));
        actualDetail.setEditable(false);
        JPanel detail = new JPanel(new BorderLayout());
        JPanel flags = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        flags.add(dataMode);
        flags.add(exampleMode);
        JPanel detailActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        detailActions.add(repeat);
        detailActions.add(foldDetail);
        JPanel detailHeader = new JPanel(new BorderLayout());
        detailHeader.add(flags, BorderLayout.WEST);
        detailHeader.add(detailActions, BorderLayout.EAST);
        JPanel head = new JPanel(new BorderLayout());
        head.add(detailStatus, BorderLayout.NORTH);
        head.add(paramPanel, BorderLayout.CENTER);
        detail.add(head, BorderLayout.NORTH);
        detail.add(details, BorderLayout.CENTER);
        JPanel detailArea = new JPanel(new BorderLayout());
        detailArea.add(detailHeader, BorderLayout.NORTH);
        detailArea.add(detail, BorderLayout.CENTER);
        add(detailArea, BorderLayout.SOUTH);
        detailPanel = detail;
        repeat.addActionListener(e -> repeatAction.run());
        foldDetail.addActionListener(e -> detailPanel.setVisible(foldDetail.isSelected()));
        table.getSelectionModel().addListSelectionListener(e -> { refreshDetail(); selectionChanged.run(); });
        model.addTableModelListener(e -> refreshDetail());
        dataMode.addActionListener(e -> saveDetail());
        exampleMode.addActionListener(e -> saveDetail());
        DocumentListener detailListener = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { saveDetail(); }
            public void removeUpdate(DocumentEvent e) { saveDetail(); }
            public void changedUpdate(DocumentEvent e) {}
        };
        inputDetail.getDocument().addDocumentListener(detailListener);
        expectedDetail.getDocument().addDocumentListener(detailListener);
        for (int column : new int[]{COL_ACTUAL, COL_EXPECTED, COL_INPUT, COL_INDEX})
            table.removeColumn(table.getColumnModel().getColumn(table.convertColumnIndexToView(column)));

        // Mostrar resultados no es una edición: no debe provocar un guardado.
        model.addTableModelListener(e -> {
            if (!model.showingResults) {
                notifyChanged();
            }
        });
        methodField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                notifyChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                notifyChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                notifyChanged();
            }
        });
    }

    /** Carga el método y los casos de una sesión. */
    public void setState(String method, List<TestCase> cases) {
        methodField.setText(method == null ? "" : method);
        model.replaceAll(cases);
    }

    /** Acción del botón Generar. */
    public void setGenerateAction(Runnable action) {
        generateAction = action;
    }

    /** Añade casos al final de la tabla (los generados). */
    public void addCases(List<TestCase> cases) {
        model.addAll(cases);
    }

    /** Avisa cuando cambian el método o los casos (para autoguardado). */
    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    private void notifyChanged() {
        for (Runnable listener : changeListeners) {
            listener.run();
        }
    }

    public String getMethodName() {
        return methodField.getText().trim();
    }

    /** Copias de los casos actuales, para ejecutarlos sin que cambien mientras corren. */
    public List<TestCase> snapshotCases() {
        List<TestCase> copies = model.snapshot();
        for (TestCase c : copies) if (c.data) c.signature = signature;
        return copies;
    }

    /** Cambiar la firma conserva los casos y marca los de datos que ya no encajan. */
    public void setSignature(codebench.engine.ProblemSignature value) {
        signature = value;
        for (Row row : model.rows) {
            row.review = row.testCase.data && needsReview(row.testCase, value);
        }
        model.refreshResults(new ArrayList<>(model.rows));
        refreshDetail();
    }
    public void setMethodName(String name) { methodField.setText(name); }
    public void onMethodChange(Runnable action) { methodChanged = action; }

    /**
     * Primer caso de datos que no encaja con la firma, o null si todos encajan. Lo selecciona para
     * que el campo se pueda corregir; el texto pegado no se toca. Con {@code selectedOnly} solo mira la fila activa.
     */
    public String firstTypedError(boolean selectedOnly) {
        List<Row> rows = selectedOnly
                ? (hasSelection() ? Collections.singletonList(model.rowAt(table.getSelectedRow())) : Collections.<Row>emptyList())
                : model.copyRows();
        for (Row row : rows) {
            if (!row.testCase.data) {
                continue;
            }
            TestCase copy = row.testCase.copy();
            copy.signature = signature;
            try {
                codebench.engine.TypedData.validate(copy);
            } catch (RuntimeException ex) {
                int index = model.rows.indexOf(row);
                if (index >= 0) {
                    table.setRowSelectionInterval(index, index);
                }
                return row.testCase.getName() + ": " + ex.getMessage();
            }
        }
        return null;
    }

    private static boolean needsReview(TestCase c, codebench.engine.ProblemSignature s) {
        if (s == null) {
            return true;
        }
        TestCase copy = c.copy();
        copy.signature = s;
        try {
            codebench.engine.TypedData.validate(copy);
            return false;
        } catch (RuntimeException ex) {
            return true;
        }
    }

    /** Aviso sobre el argumento que se compara tras ejecutar, si la firma lo indica. */
    private String observedNote(Row row) {
        if (signature == null || !row.testCase.data || signature.observedArgument < 0) {
            return "";
        }
        return Texts.format("tests.observedArg", signature.names.get(signature.observedArgument)) + "\n";
    }

    /** Un campo por parámetro, solo para casos de datos. Se reconstruye al cambiar de caso o de firma. */
    private void rebuildParamFields(Row row) {
        boolean typed = row != null && row.testCase.data && signature != null;
        if (row == shownRow && signature == shownSignature && typed == shownTyped) {
            return;
        }
        shownRow = row;
        shownSignature = signature;
        shownTyped = typed;
        paramFields.clear();
        paramPanel.removeAll();
        paramPanel.setVisible(typed);
        if (typed) {
            for (int i = 0; i < signature.names.size(); i++) {
                JTextField field = new JTextField();
                field.setFont(Theme.MONO);
                field.setBackground(Theme.SURFACE);
                field.setForeground(Theme.TEXT);
                field.setCaretColor(Theme.ACCENT);
                field.getAccessibleContext().setAccessibleName(signature.names.get(i));
                field.getDocument().addDocumentListener(new DocumentListener() {
                    public void insertUpdate(DocumentEvent e) { composeFromFields(); }
                    public void removeUpdate(DocumentEvent e) { composeFromFields(); }
                    public void changedUpdate(DocumentEvent e) { }
                });
                paramFields.add(field);
                paramPanel.add(new JLabel(signature.names.get(i) + ": " + signature.types.get(i)));
                paramPanel.add(field);
            }
        }
        paramPanel.revalidate();
        paramPanel.repaint();
    }

    private void fillParamFields(Row row) {
        if (row == null || !row.testCase.data || signature == null) {
            return;
        }
        Map<String, String> values = codebench.engine.TypedData.fieldsOf(row.testCase.getInput());
        for (int i = 0; i < paramFields.size() && i < signature.names.size(); i++) {
            String text = values.containsKey(signature.names.get(i)) ? values.get(signature.names.get(i)) : "";
            if (!paramFields.get(i).getText().equals(text)) {
                paramFields.get(i).setText(text);
            }
        }
    }

    /** Escribe la entrada a partir de los campos. Mientras se teclea no se vuelven a rellenar los campos. */
    private void composeFromFields() {
        if (showingDetail || !hasSelection() || signature == null) {
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < paramFields.size(); i++) {
            values.put(signature.names.get(i), paramFields.get(i).getText());
        }
        showingDetail = true;
        inputDetail.setText(codebench.engine.TypedData.inputOf(values));
        showingDetail = false;
        saveDetail();
    }
    /** Acción de «Repetir caso»: la fija la ventana principal. */
    public void setRepeatAction(Runnable action) { repeatAction = action; }
    /** Mientras hay una ejecución, «Repetir caso» queda deshabilitado. */
    public void setBusy(boolean value) { busy = value; refreshDetail(); }
    public String selectedCaseName() { return hasSelection() ? model.rowAt(table.getSelectedRow()).testCase.getName() : ""; }
    public void onSelection(Runnable action) { selectionChanged = action; }
    public boolean hasSelection() { return table.getSelectedRowCount() == 1; }
    public void selectCase(String id) {
        for (int i = 0; i < model.rows.size(); i++)
            if (model.rows.get(i).testCase.id.equals(id)) table.setRowSelectionInterval(i, i);
    }
    public void staleResults() {
        for (Row row : model.rows) row.stale = row.result != null;
        refreshDetail();
    }
    private JPanel detailField(String title, javax.swing.JTextArea area) {
        JPanel panel = new JPanel(new BorderLayout());
        area.setFont(Theme.MONO);
        area.setBackground(Theme.SURFACE);
        area.setForeground(Theme.TEXT);
        area.setCaretColor(Theme.ACCENT);
        area.setLineWrap(true);
        area.getAccessibleContext().setAccessibleName(title);
        panel.add(new JLabel(title), BorderLayout.NORTH);
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        return panel;
    }
    private void refreshDetail() {
        if (showingDetail) return;
        showingDetail = true;
        Row row = hasSelection() ? model.rowAt(table.getSelectedRow()) : null;
        inputDetail.setEnabled(row != null);
        expectedDetail.setEnabled(row != null);
        dataMode.setEnabled(row != null && (signature != null || row.testCase.data));
        exampleMode.setEnabled(row != null);
        repeat.setEnabled(row != null && !busy);
        inputDetail.setText(row == null ? "" : row.testCase.getInput());
        expectedDetail.setText(row == null ? "" : row.testCase.getExpected());
        actualDetail.setText(row == null || row.result == null ? "" : observedNote(row) + row.result.getActual() + "\n" + row.result.getMessage());
        dataMode.setSelected(row != null && row.testCase.data);
        exampleMode.setSelected(row != null && row.testCase.example);
        detailStatus.setText(row == null ? Texts.get("leet.selectCase")
                : row.testCase.getName() + " · " + stateOf(row));
        rebuildParamFields(row);
        fillParamFields(row);
        detailStatus.setToolTipText(row == null ? "" : row.testCase.provenance);
        showingDetail = false;
    }
    /** Estado legible de una fila: anterior, detenida, sin esperado, en ejecución, pendiente o el resultado. */
    private static String stateOf(Row row) {
        if (row.review) return Texts.get("tests.review");
        if (row.testCase.data && !row.testCase.hasExpected) return Texts.get("tests.noExpected");
        if (row.stale) return Texts.get("leet.stale");
        if (row.cancelled) return Texts.get("status.stopped");
        if (!row.testCase.hasExpected) return Texts.get("leet.noExpected");
        if (row.running) return Texts.get("status.running");
        if (row.result == null) return Texts.get("tests.pending");
        return row.result.getStatus().getLabel();
    }
    private void saveDetail() {
        if (showingDetail || !hasSelection()) return;
        Row row = model.rowAt(table.getSelectedRow());
        row.testCase.setInput(inputDetail.getText());
        row.testCase.setExpected(expectedDetail.getText());
        row.testCase.hasExpected = !expectedDetail.getText().isEmpty();
        row.testCase.data = dataMode.isSelected();
        row.testCase.example = exampleMode.isSelected();
        row.revision++;
        row.review = row.testCase.data && needsReview(row.testCase, signature);
        row.result = null;
        row.stale = false;
        showingDetail = true;
        model.fireTableRowsUpdated(table.getSelectedRow(), table.getSelectedRow());
        rebuildParamFields(row);
        fillParamFields(row);
        showingDetail = false;
    }

    public int getCaseCount() {
        return model.getRowCount();
    }

    /** Aplica el valor de la celda que se está editando: si no, se probaría el valor anterior. */
    public void commitEdit() {
        if (table.isEditing() && !table.getCellEditor().stopCellEditing()) {
            table.getCellEditor().cancelCellEditing();
        }
    }

    /** Mientras hay una ejecución no se pueden generar casos. */
    public void setGenerateEnabled(boolean enabled) {
        generate.setEnabled(enabled);
    }

    /** Borra los resultados anteriores y recuerda qué filas se van a probar. */
    public void beginRun() {
        beginRun(false);
    }

    public List<TestCase> beginRun(boolean selectedOnly) {
        runRows = model.copyRows();
        if (selectedOnly) {
            runRows = hasSelection() ? new ArrayList<>(Collections.singletonList(model.rowAt(table.getSelectedRow()))) : new ArrayList<>();
        }
        // Un caso de datos sin esperado no se ejecuta ni cuenta hasta que lo tenga.
        List<Row> runnable = new ArrayList<>();
        for (Row row : runRows) {
            if (!row.testCase.data || row.testCase.hasExpected) {
                runnable.add(row);
            }
        }
        runRows = runnable;
        runInputs.clear();
        runRevisions.clear();
        for (Row row : runRows) {
            row.result = null;
            row.running = false;
            row.cancelled = false;
            row.stale = false;
            TestCase copy = row.testCase.copy();
            if (copy.data) copy.signature = signature;
            runInputs.add(copy);
            runRevisions.add(row.revision);
        }
        model.refreshResults(runRows);
        return new ArrayList<>(runInputs);
    }

    /** Marca el caso que se está ejecutando. */
    public void showRunning(int index) {
        Row row = currentRunRow(index);
        if (row != null) {
            row.running = true;
            model.refreshResults(Collections.singletonList(row));
        }
    }

    public void showResult(TestResult result) {
        Row row = currentRunRow(result.getIndex());
        if (row != null) {
            row.running = false;
            row.result = result;
            model.refreshResults(Collections.singletonList(row));
        }
    }

    /** Fila de la ejecución en curso: solo si sigue en la tabla y su entrada no cambió desde que empezó. */
    private Row currentRunRow(int index) {
        if (index < 0 || index >= runRows.size()) {
            return null;
        }
        Row row = runRows.get(index);
        if (!model.rows.contains(row) || row.revision != runRevisions.get(index)) {
            return null;
        }
        return row;
    }

    /** Quita las marcas de ejecución, por ejemplo al detenerla a mitad. */
    public void endRun() {
        for (Row row : runRows) {
            row.running = false;
        }
        model.refreshResults(runRows);
        runRows = new ArrayList<>();
        runRevisions.clear();
    }
    public void cancelRun() {
        for (Row row : runRows) if (row.result == null) row.cancelled = true;
        endRun();
    }

    private void addCaseAndEdit() {
        commitEdit();
        model.addCase();
        int row = model.getRowCount() - 1;
        table.setRowSelectionInterval(row, row);
        table.scrollRectToVisible(table.getCellRect(row, COL_INPUT, true));
        if (table.editCellAt(row, COL_INPUT)) {
            table.getEditorComponent().requestFocusInWindow();
        }
    }

    private void removeSelected() {
        commitEdit();
        int[] selected = table.getSelectedRows();
        if (selected.length == 0) {
            return;
        }
        model.removeSelected(selected);
        int next = Math.min(selected[0], model.getRowCount() - 1);
        if (next >= 0) {
            table.setRowSelectionInterval(next, next);
        }
    }

    private void configureTable() {
        table.setFont(Theme.UI_SMALL);
        table.setForeground(Theme.TEXT);
        table.setBackground(Theme.SURFACE);
        table.setSelectionBackground(Theme.SELECTION);
        table.setSelectionForeground(Theme.TEXT);
        table.setRowHeight(26);
        table.setShowGrid(false);
        table.setIntercellSpacing(new java.awt.Dimension(0, 0));
        table.setFillsViewportHeight(true);
        // Las columnas se reparten el ancho disponible sin bajar de su mínimo: la tabla cabe en 820 px.
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        // Al pulsar fuera de la celda se conserva lo escrito.
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);

        JTableHeader header = table.getTableHeader();
        header.setBackground(Theme.SURFACE_HIGH);
        header.setForeground(Theme.TEXT_MUTED);
        header.setFont(Theme.UI_HEADER);
        header.setReorderingAllowed(false);

        int[] widths = {26, 100, 130, 64, 64, 84};
        int[] minWidths = {24, 72, 90, 52, 52, 76};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(i).setMinWidth(minWidths[i]);
        }
        table.getColumnModel().getColumn(COL_STATUS).setCellRenderer(new StatusRenderer());
        table.getColumnModel().getColumn(COL_INDEX).setCellRenderer(new IndexRenderer());
        table.getColumnModel().getColumn(COL_NAME).setCellRenderer(new NameRenderer());
    }

    private static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        return l;
    }

    /** Colorea el estado: aprobado en verde, fallido o error en rojo suave, tiempo agotado en ámbar. */
    private final class StatusRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
            Row r = model.rowAt(row);
            Color color = Theme.TEXT_MUTED;
            if (r != null && r.result != null) {
                switch (r.result.getStatus()) {
                    case PASSED:
                        color = Theme.SUCCESS;
                        break;
                    case TIMEOUT:
                        color = Theme.WARNING;
                        break;
                    default:
                        color = Theme.ERROR_TEXT;
                        break;
                }
            }
            if (!isSelected) {
                c.setForeground(color);
            }
            return c;
        }
    }

    /** Número del caso o, tras ejecutarlo, su resultado: la columna Estado no cabe con el panel estrecho. */
    private final class IndexRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
            StateIcon icon = iconFor(model.rowAt(row));
            setIcon(icon);
            setText(icon == null ? String.valueOf(value) : "");
            setHorizontalAlignment(CENTER);
            setForeground(Theme.TEXT_MUTED);
            return this;
        }
    }

    private static StateIcon iconFor(Row row) {
        if (row == null || (row.result == null && !row.running)) {
            return null;
        }
        if (row.running) {
            return StateIcon.WORKING;
        }
        switch (row.result.getStatus()) {
            case PASSED:
                return StateIcon.OK;
            case TIMEOUT:
                return StateIcon.WARNING;
            default:
                return StateIcon.ERROR;
        }
    }

    /** Los ejemplos del enunciado llevan una marca de texto; el nombre guardado no cambia. */
    private final class NameRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
            Row r = model.rowAt(row);
            if (r != null && r.testCase.example) {
                setText(Texts.get("leet.exampleTag") + " · " + value);
            }
            return this;
        }
    }

    /** Tabla que explica qué hacer cuando no hay casos de prueba. */
    private final class EmptyAwareTable extends JTable {

        private final String emptyText = Texts.get("tests.empty");

        EmptyAwareTable(javax.swing.table.TableModel model) {
            super(model);
        }

        /** El detalle completo del caso: las columnas suelen cortar los valores. */
        @Override
        public String getToolTipText(MouseEvent e) {
            Row row = TestCasesPanel.this.model.rowAt(rowAtPoint(e.getPoint()));
            if (row == null) {
                return null;
            }
            String text = row.testCase.getName() + " · " + Texts.get("col.input") + ": " + row.testCase.getInput()
                    + " · " + Texts.get("col.expected") + ": " + row.testCase.getExpected();
            if (row.result != null) {
                text += " · " + Texts.get("col.actual") + ": " + row.result.getActual()
                        + " · " + row.result.getStatus().getLabel();
            }
            return text.length() > 300 ? text.substring(0, 300) + "…" : text;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getRowCount() == 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setFont(Theme.UI_SMALL);
                    g2.setColor(Theme.TEXT_MUTED);
                    g2.drawString(emptyText, 8, 24);
                } finally {
                    g2.dispose();
                }
            }
        }
    }

    private static final class Row {
        final TestCase testCase;
        TestResult result;
        boolean running;
        boolean stale;
        boolean cancelled;
        /** Sube con cada cambio de entrada o esperado: un resultado de una versión anterior no se acepta. */
        long revision;
        /** Caso de datos que no encaja con la firma actual: hay que revisarlo antes de ejecutarlo. */
        boolean review;

        Row(TestCase testCase) {
            this.testCase = testCase;
        }
    }

    /** Modelo de la tabla: los casos editables y el último resultado de cada uno. */
    private final class CaseModel extends AbstractTableModel {

        private final String[] columns = {Texts.get("col.number"), Texts.get("col.name"), Texts.get("col.input"), Texts.get("col.expected"), Texts.get("col.actual"), Texts.get("col.status")};
        private final List<Row> rows = new ArrayList<>();
        private boolean showingResults;

        List<Row> copyRows() {
            return new ArrayList<>(rows);
        }

        void addCase() {
            addCase(new TestCase(Texts.format("tests.newCase", rows.size() + 1), "", ""));
        }

        void addCase(TestCase testCase) {
            rows.add(new Row(testCase));
            fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
        }

        void addAll(List<TestCase> cases) {
            if (cases.isEmpty()) {
                return;
            }
            int first = rows.size();
            for (TestCase c : cases) {
                rows.add(new Row(c));
            }
            fireTableRowsInserted(first, rows.size() - 1);
        }

        void replaceAll(List<TestCase> cases) {
            rows.clear();
            for (TestCase c : cases) {
                rows.add(new Row(c.copy()));
            }
            fireTableDataChanged();
        }

        /** {@code selected} viene ordenado: se recorre del final al principio para no desplazar los índices. */
        void removeSelected(int[] selected) {
            for (int i = selected.length - 1; i >= 0; i--) {
                rows.remove(selected[i]);
                fireTableRowsDeleted(selected[i], selected[i]);
            }
        }

        List<TestCase> snapshot() {
            List<TestCase> copies = new ArrayList<>();
            for (Row row : rows) {
                copies.add(row.testCase.copy());
            }
            return copies;
        }

        /** Repinta solo las filas indicadas: conserva la selección y la celda que se esté editando. */
        void refreshResults(List<Row> changed) {
            showingResults = true;
            try {
                for (Row row : changed) {
                    int index = rows.indexOf(row);
                    if (index >= 0) {
                        fireTableRowsUpdated(index, index);
                    }
                }
            } finally {
                showingResults = false;
            }
        }

        Row rowAt(int index) {
            return index >= 0 && index < rows.size() ? rows.get(index) : null;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == COL_NAME || columnIndex == COL_INPUT || columnIndex == COL_EXPECTED;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            Row row = rows.get(rowIndex);
            TestCase c = row.testCase;
            TestResult r = row.result;
            switch (columnIndex) {
                case COL_INDEX:
                    return rowIndex + 1;
                case COL_NAME:
                    return c.getName();
                case COL_INPUT:
                    return c.getInput();
                case COL_EXPECTED:
                    return c.getExpected();
                case COL_ACTUAL:
                    return r == null ? "—" : (r.getActual().isEmpty() ? Texts.get("tests.emptyValue") : r.getActual().replace('\n', ' '));
                case COL_STATUS:
                    if (row.running) {
                        return Texts.get("status.running");
                    }
                    if (row.testCase.data && !row.testCase.hasExpected) {
                        return Texts.get("tests.noExpected");
                    }
                    if (row.review) {
                        return Texts.get("tests.review");
                    }
                    if (r == null) {
                        return row.cancelled ? Texts.get("status.stopped") : Texts.get("tests.pending");
                    }
                    return row.stale ? Texts.get("tests.previous") : r.getStatus().getLabel();
                default:
                    return "";
            }
        }

        @Override
        public void setValueAt(Object value, int rowIndex, int columnIndex) {
            TestCase c = rows.get(rowIndex).testCase;
            String text = value == null ? "" : value.toString();
            if (text.equals(getValueAt(rowIndex, columnIndex))) {
                return;
            }
            if (columnIndex != COL_NAME) {
                // El resultado era de los valores anteriores.
                rows.get(rowIndex).result = null;
                rows.get(rowIndex).revision++;
                rows.get(rowIndex).review = rows.get(rowIndex).testCase.data && needsReview(c, signature);
            }
            if (columnIndex == COL_NAME) {
                c.setName(text);
            } else if (columnIndex == COL_INPUT) {
                c.setInput(text);
            } else if (columnIndex == COL_EXPECTED) {
                c.setExpected(text);
            }
            fireTableRowsUpdated(rowIndex, rowIndex);
        }
    }
}
