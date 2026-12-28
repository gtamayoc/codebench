package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.Element;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Consola de solo lectura: distingue por color salida, errores y mensajes de la aplicación.
 *
 * {@link #append} se puede llamar desde cualquier hilo. El texto se acumula y se vuelca por lotes en el
 * hilo de eventos; si un volcado tarda, el siguiente se retrasa en proporción. Así un programa que imprime
 * sin parar no bloquea la interfaz. Solo se conservan las últimas líneas.
 */
final class ConsoleView extends JPanel {

    enum Kind { OUT, ERR, INFO, OK, WARNING, ERROR }

    /** Abre una línea de código al pulsar su referencia en la consola. */
    interface SourceOpener {
        void open(String fileName, int line);
    }

    static final int MAX_LINES = 2_000;
    static final int MAX_CHARS = 64 * 1024;
    private static final int FLUSH_MS = 40;
    private static final int BOTTOM_TOLERANCE = 24;
    private static final Object LINK = new Object();
    private static final Pattern SOURCE_REF = Pattern.compile(
            "(?<file>[\\w$-]+\\.(?:java|kt)):(?<line>\\d+)|File \"(?<py>[^\"]+)\", line (?<pyline>\\d+)");
    private static final Map<Kind, AttributeSet> STYLES = styles();

    private static final class Chunk {
        final Kind kind;
        final StringBuilder text = new StringBuilder();

        Chunk(Kind kind) {
            this.kind = kind;
        }
    }

    private static final class Link {
        final String file;
        final int line;

        Link(String file, int line) {
            this.file = file;
            this.line = line;
        }
    }

    private final Deque<Chunk> pending = new ArrayDeque<>();
    private int pendingChars;
    private boolean scheduled;

    private final String emptyText;
    private final JTextPane pane = new JTextPane() {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() == 0) {
                paintEmptyText((Graphics2D) g);
            }
        }
    };
    private final JScrollPane scroll = new JScrollPane(pane);
    private final JLabel trimmedNotice = new JLabel(Texts.format("console.trimmed", String.valueOf(MAX_LINES)));
    private final Timer flushTimer = new Timer(FLUSH_MS, e -> flush());
    private SourceOpener opener;
    private Runnable contentListener = () -> { };

    ConsoleView(String emptyText) {
        super(new BorderLayout());
        this.emptyText = emptyText;
        setOpaque(false);

        pane.setEditable(false);
        pane.setFont(Theme.MONO);
        pane.setBackground(Theme.SURFACE);
        pane.setForeground(Theme.TEXT);
        pane.setSelectionColor(Theme.SELECTION);
        pane.setSelectedTextColor(Theme.TEXT);
        pane.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        // El desplazamiento lo decide la consola: sigue la salida solo si el usuario está al final.
        ((DefaultCaret) pane.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);

        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        trimmedNotice.setFont(Theme.UI_HEADER);
        trimmedNotice.setForeground(Theme.TEXT_MUTED);
        trimmedNotice.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        trimmedNotice.setVisible(false);

        add(trimmedNotice, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);

        flushTimer.setRepeats(false);
        installLinks();
        installMenu();
    }

    void setSourceOpener(SourceOpener sourceOpener) {
        opener = sourceOpener;
    }

    /** Avisa cuando la consola pasa a tener texto o a quedar vacía. */
    void setContentListener(Runnable listener) {
        contentListener = listener;
    }

    boolean isEmpty() {
        return pane.getDocument().getLength() == 0;
    }

    String getText() {
        try {
            return pane.getDocument().getText(0, pane.getDocument().getLength());
        } catch (BadLocationException e) {
            return "";
        }
    }

    /** Vacía la consola y descarta la salida que aún no se ha mostrado. */
    void clear() {
        synchronized (pending) {
            pending.clear();
            pendingChars = 0;
        }
        pane.setText("");
        trimmedNotice.setVisible(false);
        contentListener.run();
    }

    void line(Kind kind, String text) {
        append(kind, text + "\n");
    }

    /** Última línea de una ejecución: siempre en su propia línea, aunque la salida no acabe en salto. */
    void closingLine(Kind kind, String text) {
        flush();
        String current = getText();
        line(kind, (current.isEmpty() || current.endsWith("\n") ? "" : "\n") + text);
        flush();
    }

    /** Añade texto. Seguro desde cualquier hilo. */
    void append(Kind kind, String text) {
        String clean = text.indexOf('\r') < 0 ? text : text.replace("\r", "");
        if (clean.isEmpty()) {
            return;
        }
        boolean schedule;
        synchronized (pending) {
            Chunk last = pending.peekLast();
            if (last == null || last.kind != kind) {
                last = new Chunk(kind);
                pending.addLast(last);
            }
            last.text.append(clean);
            pendingChars += clean.length();
            dropOldestPending();
            schedule = !scheduled;
            scheduled = true;
        }
        if (schedule) {
            SwingUtilities.invokeLater(flushTimer::start);
        }
    }

    private void dropOldestPending() {
        while (pendingChars > MAX_CHARS * 2) {
            Chunk first = pending.peekFirst();
            int excess = pendingChars - MAX_CHARS;
            if (first.text.length() <= excess) {
                pending.removeFirst();
                pendingChars -= first.text.length();
            } else {
                first.text.delete(0, excess);
                pendingChars -= excess;
            }
        }
    }

    /** Muestra ya lo pendiente. Debe llamarse en el hilo de eventos. */
    void flush() {
        flushTimer.stop();
        Deque<Chunk> batch;
        synchronized (pending) {
            scheduled = false;
            if (pending.isEmpty()) {
                return;
            }
            batch = new ArrayDeque<>(pending);
            pending.clear();
            pendingChars = 0;
        }
        long start = System.nanoTime();
        boolean wasEmpty = isEmpty();
        boolean follow = isFollowing();
        StyledDocument doc = pane.getStyledDocument();
        try {
            for (Chunk chunk : batch) {
                int from = doc.getLength();
                doc.insertString(from, chunk.text.toString(), STYLES.get(chunk.kind));
                if (chunk.kind == Kind.ERR || chunk.kind == Kind.ERROR) {
                    markLinks(doc, from);
                }
            }
            trim(doc);
        } catch (BadLocationException ignored) {
            // No ocurre: solo se escribe al final y desde este hilo.
        }
        if (follow) {
            scrollToEnd();
        }
        if (wasEmpty) {
            contentListener.run();
        }
        int costMs = (int) ((System.nanoTime() - start) / 1_000_000);
        flushTimer.setInitialDelay(Math.max(FLUSH_MS, costMs * 3));
    }

    private void trim(StyledDocument doc) throws BadLocationException {
        Element root = doc.getDefaultRootElement();
        int cut = 0;
        if (root.getElementCount() > MAX_LINES) {
            cut = root.getElement(root.getElementCount() - MAX_LINES).getStartOffset();
        }
        if (doc.getLength() - cut > MAX_CHARS) {
            int lineEnd = root.getElement(root.getElementIndex(doc.getLength() - MAX_CHARS)).getEndOffset();
            // Una única línea enorme no tiene un corte limpio: se corta por caracteres.
            cut = lineEnd < doc.getLength() ? lineEnd : doc.getLength() - MAX_CHARS;
        }
        if (cut > 0) {
            doc.remove(0, cut);
            trimmedNotice.setVisible(true);
        }
    }

    private boolean isFollowing() {
        JScrollBar bar = scroll.getVerticalScrollBar();
        boolean atEnd = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - BOTTOM_TOLERANCE;
        return atEnd && pane.getSelectionStart() == pane.getSelectionEnd();
    }

    private void scrollToEnd() {
        scroll.validate();
        JScrollBar bar = scroll.getVerticalScrollBar();
        bar.setValue(bar.getMaximum());
    }

    /** Vuelve al principio: útil cuando el contenido llega completo y se lee desde arriba. */
    void scrollToStart() {
        flush();
        scroll.validate();
        scroll.getVerticalScrollBar().setValue(0);
    }

    // ── Referencias a líneas de código ──────────────────────────────

    private void markLinks(StyledDocument doc, int from) throws BadLocationException {
        int start = doc.getParagraphElement(from).getStartOffset();
        Matcher m = SOURCE_REF.matcher(doc.getText(start, doc.getLength() - start));
        while (m.find()) {
            boolean python = m.group("py") != null;
            String file = python ? m.group("py") : m.group("file");
            int line;
            try {
                line = Integer.parseInt(python ? m.group("pyline") : m.group("line"));
            } catch (NumberFormatException e) {
                continue;
            }
            SimpleAttributeSet link = new SimpleAttributeSet();
            link.addAttribute(LINK, new Link(file, line));
            StyleConstants.setUnderline(link, true);
            StyleConstants.setForeground(link, Theme.ACCENT_TEXT);
            doc.setCharacterAttributes(start + m.start(), m.end() - m.start(), link, false);
        }
    }

    private void installLinks() {
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                boolean over = opener != null && linkAt(e) != null;
                Cursor wanted = Cursor.getPredefinedCursor(over ? Cursor.HAND_CURSOR : Cursor.TEXT_CURSOR);
                if (pane.getCursor() != wanted) {
                    pane.setCursor(wanted);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                Link link = SwingUtilities.isLeftMouseButton(e) ? linkAt(e) : null;
                if (link != null && opener != null) {
                    opener.open(link.file, link.line);
                }
            }
        };
        pane.addMouseListener(mouse);
        pane.addMouseMotionListener(mouse);
        Dialogs.onKey(pane, JComponent.WHEN_FOCUSED, "ENTER", this::openLinkInCaretLine);
    }

    private Link linkAt(MouseEvent e) {
        int offset = pane.viewToModel2D(e.getPoint());
        if (offset < 0 || offset >= pane.getDocument().getLength()) {
            return null;
        }
        return (Link) pane.getStyledDocument().getCharacterElement(offset).getAttributes().getAttribute(LINK);
    }

    private void openLinkInCaretLine() {
        Element line = pane.getStyledDocument().getParagraphElement(pane.getCaretPosition());
        for (int i = 0; i < line.getElementCount(); i++) {
            Link link = (Link) line.getElement(i).getAttributes().getAttribute(LINK);
            if (link != null && opener != null) {
                opener.open(link.file, link.line);
                return;
            }
        }
    }

    // ── Menú contextual ─────────────────────────────────────────────

    private void installMenu() {
        JMenuItem copy = new JMenuItem(Texts.get("action.copy"));
        JMenuItem copyAll = new JMenuItem(Texts.get("action.copyAll"));
        JMenuItem clear = new JMenuItem(Texts.get("onlicode.clear"));
        copy.addActionListener(e -> pane.copy());
        copyAll.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(getText()), null));
        clear.addActionListener(e -> clear());
        JPopupMenu menu = new JPopupMenu() {
            @Override
            public void show(java.awt.Component invoker, int x, int y) {
                copy.setEnabled(pane.getSelectionStart() != pane.getSelectionEnd());
                copyAll.setEnabled(!isEmpty());
                clear.setEnabled(!isEmpty());
                super.show(invoker, x, y);
            }
        };
        menu.add(copy);
        menu.add(copyAll);
        menu.addSeparator();
        menu.add(clear);
        pane.setComponentPopupMenu(menu);
    }

    private void paintEmptyText(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(Theme.UI_SMALL);
        g.setColor(Theme.TEXT_MUTED);
        int y = 8 + g.getFontMetrics().getAscent();
        for (String line : emptyText.split("\n")) {
            g.drawString(line, 12, y);
            y += g.getFontMetrics().getHeight() + 2;
        }
    }

    private static Map<Kind, AttributeSet> styles() {
        Map<Kind, AttributeSet> map = new EnumMap<>(Kind.class);
        map.put(Kind.OUT, style(Theme.TEXT));
        map.put(Kind.ERR, style(Theme.ERROR_TEXT));
        map.put(Kind.INFO, style(Theme.TEXT_MUTED));
        map.put(Kind.OK, style(Theme.SUCCESS));
        map.put(Kind.WARNING, style(Theme.WARNING));
        map.put(Kind.ERROR, style(Theme.ERROR_TEXT));
        return map;
    }

    private static AttributeSet style(Color color) {
        SimpleAttributeSet set = new SimpleAttributeSet();
        StyleConstants.setForeground(set, color);
        StyleConstants.setFontFamily(set, Theme.MONO.getFamily());
        StyleConstants.setFontSize(set, Theme.MONO.getSize());
        return set;
    }
}
