package codebench.ui;

import codebench.i18n.Texts;

import codebench.engine.CodeRunner;
import codebench.engine.Environment;
import codebench.engine.TestCase;
import codebench.engine.TestRunner;
import codebench.engine.VersionComparator;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compara versiones de la solución (sección 3.5 del PRD). Elige las versiones, ejecuta cada una
 * varias veces con los casos de la sesión y muestra mediana, mínimo, máximo y desviación.
 */
public final class ComparisonDialog extends JDialog {

    static final int REPETITIONS = 5;
    private static final double MEMORY_TIE_MB = 0.05;

    private final String method;
    private final List<TestCase> cases;
    private final Environment env;
    private final List<JCheckBox> boxes = new ArrayList<>();
    private final List<VersionComparator.Candidate> candidates;
    private final ResultsModel model = new ResultsModel();
    private final JTable table = new JTable(model);
    private final JLabel status = new JLabel(Texts.get("compare.hint"));
    private final ActionButton compareButton = new ActionButton(Texts.get("action.compare"), ActionButton.Style.PRIMARY);
    private final VersionComparator comparator = new VersionComparator(TestRunner.defaultRunner());

    private StoppableWorker<?, ?> worker;

    private ComparisonDialog(Frame owner, List<VersionComparator.Candidate> candidates,
                             String method, List<TestCase> cases, Environment env) {
        super(owner, Texts.get("compare.windowTitle"), true);
        this.candidates = candidates;
        this.method = method;
        this.cases = cases;
        this.env = env;
        setUndecorated(true);

        JPanel header = Dialogs.header(this, Texts.get("compare.title"));

        JPanel choices = new JPanel();
        choices.setLayout(new javax.swing.BoxLayout(choices, javax.swing.BoxLayout.Y_AXIS));
        choices.setOpaque(false);
        choices.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        for (VersionComparator.Candidate c : candidates) {
            JCheckBox box = new JCheckBox(c.getName(), true);
            box.setFont(Theme.UI_SMALL);
            box.setForeground(Theme.TEXT);
            box.setOpaque(false);
            box.addItemListener(e -> updateChoice());
            boxes.add(box);
            choices.add(box);
        }
        choices.setPreferredSize(new Dimension(200, 0));
        JLabel reps = new JLabel(Texts.format("compare.reps", REPETITIONS));
        reps.setFont(Theme.UI_SMALL);
        reps.setForeground(Theme.TEXT_MUTED);
        reps.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        choices.add(reps);

        status.setFont(Theme.UI_SMALL);
        status.setForeground(Theme.TEXT_MUTED);
        status.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));

        status.setIconTextGap(6);
        compareButton.reserveWidth(Texts.get("action.compare"), Texts.get("action.stop"), Texts.get("status.stopping"));
        compareButton.setMultiClickThreshhold(OnliCodeWindow.DOUBLE_CLICK_GUARD_MS);
        compareButton.addActionListener(e -> {
            if (worker != null) {
                stopComparison();
            } else {
                compareSelected();
            }
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        buttons.add(compareButton);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(choices, BorderLayout.CENTER);

        configureTable();
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        scroll.getViewport().setBackground(Theme.SURFACE);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setOpaque(false);
        center.add(status, BorderLayout.NORTH);
        center.add(scroll, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Theme.BACKGROUND);
        root.add(header, BorderLayout.NORTH);
        root.add(top, BorderLayout.WEST);
        root.add(center, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);

        setMinimumSize(new Dimension(760, 420));
        setSize(880, 470);
        setLocationRelativeTo(owner);
        Dialogs.closeOnEscape(this);
        updateChoice();
    }

    /** Cerrar la ventana también detiene la comparación: antes seguía ejecutándose sin que se viera. */
    @Override
    public void dispose() {
        if (worker != null) {
            worker.stop();
        }
        super.dispose();
    }

    private void updateChoice() {
        long selected = boxes.stream().filter(JCheckBox::isSelected).count();
        compareButton.setEnabled(selected >= 2);
        setStatus(selected >= 2 ? StateIcon.IDLE : StateIcon.WARNING,
                Texts.get(selected >= 2 ? "compare.hint" : "compare.selectTwo"));
    }

    private void setStatus(StateIcon icon, String text) {
        status.setIcon(icon == StateIcon.IDLE ? null : icon);
        status.setText(text);
        status.setForeground(icon == StateIcon.WORKING ? Theme.TEXT_MUTED : icon.color());
    }

    private void stopComparison() {
        worker.stop();
        compareButton.setText(Texts.get("status.stopping"));
        compareButton.setEnabled(false);
    }

    private void setRunning(StoppableWorker<?, ?> running) {
        worker = running;
        compareButton.setStyle(running == null ? ActionButton.Style.PRIMARY : ActionButton.Style.STOP);
        compareButton.setText(Texts.get(running == null ? "action.compare" : "action.stop"));
        compareButton.setEnabled(true);
        for (JCheckBox box : boxes) {
            box.setEnabled(running == null);
        }
    }

    /** Muestra la ventana de comparación (modal). */
    public static void show(Frame owner, List<VersionComparator.Candidate> candidates,
                            String method, List<TestCase> cases, Environment env) {
        new ComparisonDialog(owner, candidates, method, cases, env).setVisible(true);
    }

    private void configureTable() {
        table.setFont(Theme.UI_SMALL);
        table.setForeground(Theme.TEXT);
        table.setBackground(Theme.SURFACE);
        table.setSelectionBackground(Theme.SELECTION);
        table.setSelectionForeground(Theme.TEXT);
        table.setRowHeight(26);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        // Se reparte el ancho disponible; el veredicto tiene mínimo para seguir visible en ventanas estrechas.
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        JTableHeader header = table.getTableHeader();
        header.setBackground(Theme.SURFACE_HIGH);
        header.setForeground(Theme.TEXT_MUTED);
        header.setFont(Theme.UI_HEADER);
        header.setReorderingAllowed(false);
        int[] widths = {88, 72, 62, 62, 62, 78, 52, 150};
        int[] minWidths = {70, 60, 52, 52, 56, 64, 44, 120};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            table.getColumnModel().getColumn(i).setMinWidth(minWidths[i]);
        }
        table.getColumnModel().getColumn(ResultsModel.COL_VERDICT).setCellRenderer(new VerdictRenderer());
    }

    /** Ejecuta las versiones marcadas, una tras otra, en segundo plano. */
    private void compareSelected() {
        List<VersionComparator.Candidate> chosen = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).isSelected()) {
                chosen.add(candidates.get(i));
            }
        }
        if (chosen.size() < 2) {
            return;
        }
        model.clear();

        StoppableWorker<List<VersionComparator.Row>, String> comparison =
                new StoppableWorker<List<VersionComparator.Row>, String>() {
            @Override
            protected List<VersionComparator.Row> work() {
                List<VersionComparator.Row> rows = new ArrayList<>();
                for (int i = 0; i < chosen.size() && !isStopped(); i++) {
                    publish(Texts.format("compare.progress", chosen.get(i).getName(), i + 1, chosen.size()));
                    rows.add(comparator.compare(chosen.get(i), MainWindow.MAIN_CLASS, method, cases,
                            REPETITIONS, CodeRunner.DEFAULT_TIMEOUT_MS, env));
                }
                return rows;
            }

            @Override
            protected void process(List<String> chunks) {
                if (worker == this) {
                    setStatus(StateIcon.WORKING, chunks.get(chunks.size() - 1));
                }
            }

            @Override
            protected void done() {
                setRunning(null);
                if (isStopped()) {
                    setStatus(StateIcon.WARNING, Texts.get("status.stopped"));
                    return;
                }
                try {
                    model.setRows(get());
                    setStatus(StateIcon.OK, Texts.format("compare.done", REPETITIONS));
                } catch (Exception ex) {
                    setStatus(StateIcon.ERROR, Texts.format("error.internal", String.valueOf(ex.getMessage())));
                }
            }
        };
        setRunning(comparison);
        comparison.execute();
    }

    private static String ms(double value) {
        return Double.isNaN(value) ? "—" : String.format(Locale.ROOT, "%.3f", value);
    }

    private static String mb(double value) {
        return Double.isNaN(value) ? "—" : String.format(Locale.ROOT, "%.2f", value);
    }

    /** Veredicto: la más rápida (mediana) y la que usa menos memoria (mediana). */
    private static List<String> verdicts(List<VersionComparator.Row> rows) {
        int fastest = -1;
        int leanest = -1;
        for (int i = 0; i < rows.size(); i++) {
            VersionComparator.Row r = rows.get(i);
            if (!r.isCompiled()) {
                continue;
            }
            if (fastest < 0 || r.getRuntimeMs().getMedian() < rows.get(fastest).getRuntimeMs().getMedian()) {
                fastest = i;
            }
            if (leanest < 0 || r.getMemoryMb().getMedian() < rows.get(leanest).getMemoryMb().getMedian()) {
                leanest = i;
            }
        }
        // Diferencias de memoria menores de 0,05 MB se consideran ruido de medición: no hay ganador.
        long compiledCount = rows.stream().filter(VersionComparator.Row::isCompiled).count();
        boolean memoryTie = compiledCount >= 2 && leanest >= 0
                && rows.stream().filter(VersionComparator.Row::isCompiled)
                        .mapToDouble(r -> r.getMemoryMb().getMedian()).max().getAsDouble()
                   - rows.get(leanest).getMemoryMb().getMedian() < MEMORY_TIE_MB;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            VersionComparator.Row r = rows.get(i);
            if (!r.isCompiled()) {
                out.add(Texts.get("status.compileError"));
                continue;
            }
            List<String> tags = new ArrayList<>();
            if (i == fastest) {
                tags.add(Texts.get("verdict.fastest"));
            }
            if (i == leanest && !memoryTie) {
                tags.add(Texts.get("verdict.leanest"));
            }
            out.add(tags.isEmpty() ? "" : String.join(" · ", tags));
        }
        return out;
    }

    /** Modelo de la tabla de resultados. */
    private static final class ResultsModel extends AbstractTableModel {

        static final int COL_VERDICT = 7;
        private final String[] columns = {Texts.get("col.version"), Texts.get("col.median"), Texts.get("col.min"), Texts.get("col.max"), Texts.get("col.stddev"),
                Texts.get("col.memory"), Texts.get("col.tests"), Texts.get("col.verdict")};
        private List<VersionComparator.Row> rows = new ArrayList<>();
        private List<String> verdicts = new ArrayList<>();

        void setRows(List<VersionComparator.Row> newRows) {
            rows = new ArrayList<>(newRows);
            verdicts = verdicts(rows);
            fireTableDataChanged();
        }

        void clear() {
            rows = new ArrayList<>();
            verdicts = new ArrayList<>();
            fireTableDataChanged();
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
        public Object getValueAt(int rowIndex, int columnIndex) {
            VersionComparator.Row r = rows.get(rowIndex);
            if (!r.isCompiled()) {
                return columnIndex == 0 ? r.getName() : (columnIndex == COL_VERDICT ? verdicts.get(rowIndex) : "—");
            }
            switch (columnIndex) {
                case 0: return r.getName();
                case 1: return ms(r.getRuntimeMs().getMedian());
                case 2: return ms(r.getRuntimeMs().getMin());
                case 3: return ms(r.getRuntimeMs().getMax());
                case 4: return ms(r.getRuntimeMs().getStddev());
                case 5: return mb(r.getMemoryMb().getMedian());
                case 6: return r.getPassed() + "/" + r.getTotal();
                case COL_VERDICT: return verdicts.get(rowIndex);
                default: return "";
            }
        }
    }

    /** Resalta el veredicto: la mejor opción en verde, error en rojo. */
    private static final class VerdictRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
            String text = value == null ? "" : value.toString();
            if (!isSelected) {
                c.setForeground(text.equals(Texts.get("status.compileError")) ? Theme.ERROR_TEXT
                        : text.isEmpty() ? Theme.TEXT_MUTED : Theme.SUCCESS);
            }
            return c;
        }
    }
}
