package codebench.ui;

import codebench.i18n.Texts;

import codebench.engine.ExecutionMetrics;
import codebench.engine.ExecutionResult;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.Locale;

/**
 * Panel de rendimiento con tiles planos estilo IDE.
 */
public final class MetricsPanel extends JPanel {

    private final Tile compile = new Tile(Texts.get("metric.compile"));
    private final Tile run = new Tile(Texts.get("metric.run"));
    private final Tile jvmStart = new Tile(Texts.get("metric.jvm"));
    private final Tile threadCpu = new Tile(Texts.get("metric.threadCpu"));
    private final Tile processCpu = new Tile(Texts.get("metric.processCpu"));
    private final Tile heapUsed = new Tile(Texts.get("metric.heapUsed"));
    private final Tile heapMax = new Tile(Texts.get("metric.heapMax"));
    private final Tile jvmMemory = new Tile(Texts.get("metric.jvmMemory"));
    private final Tile status = new Tile(Texts.get("metric.status"));

    public MetricsPanel() {
        super(new GridLayout(3, 3, 1, 1));
        setBackground(Theme.OUTLINE);
        add(compile);
        add(run);
        add(jvmStart);
        add(threadCpu);
        add(processCpu);
        add(heapUsed);
        add(heapMax);
        add(jvmMemory);
        add(status);
        reset();
    }

    public void reset() {
        for (Tile t : tiles()) {
            t.set("—", Theme.TEXT_MUTED);
        }
    }

    public void show(ExecutionResult result) {
        ExecutionMetrics m = result.getMetrics();
        compile.set(ms(result.getCompileNanos()), Theme.TEXT);
        run.set(ms(result.getRunNanos()), Theme.TEXT);
        jvmStart.set(ms(result.getJvmNanos()), Theme.TEXT);
        threadCpu.set(ms(m.getThreadCpuNanos()), Theme.TEXT);
        processCpu.set(ms(m.getProcessCpuNanos()), Theme.TEXT);
        heapUsed.set(mb(m.getHeapUsedBytes()), Theme.TEXT);
        heapMax.set(mb(m.getHeapMaxBytes()), Theme.TEXT);
        jvmMemory.set(mb(m.getJvmUsedBytes()), Theme.TEXT);
        status.set(result.getStatus() == ExecutionResult.Status.OK ? Texts.get("status.ok") : result.getMessage(),
                result.getStatus() == ExecutionResult.Status.OK ? Theme.SUCCESS : Theme.ERROR_TEXT);
    }

    private Tile[] tiles() {
        return new Tile[]{compile, run, jvmStart, threadCpu, processCpu, heapUsed, heapMax, jvmMemory, status};
    }

    private static String ms(long nanos) {
        if (nanos < 0) {
            return "—";
        }
        return String.format(Locale.ROOT, "%.3f ms", nanos / 1_000_000.0);
    }

    private static String mb(long bytes) {
        if (bytes < 0) {
            return "—";
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static final class Tile extends JPanel {

        private final JLabel value = new JLabel("—");

        Tile(String name) {
            super(new BorderLayout(0, 1));
            setBackground(Theme.SURFACE);
            setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
            JLabel title = new JLabel(name);
            title.setFont(Theme.UI_HEADER);
            title.setForeground(Theme.TEXT_MUTED);
            value.setFont(Theme.MONO);
            value.setForeground(Theme.TEXT);
            add(title, BorderLayout.NORTH);
            add(value, BorderLayout.CENTER);
        }

        void set(String text, Color color) {
            value.setText(text);
            value.setForeground(color);
        }
    }
}
