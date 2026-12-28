package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.AppLog;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.ToolTipManager;
import javax.swing.event.CaretEvent;
import javax.swing.event.ChangeEvent;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.Highlighter;
import javax.swing.text.StyledDocument;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class CodeEditor extends JPanel {

    private static final String INDENT = "    ";
    private static final int HIGHLIGHT_DELAY_MS = 120;
    private static final Color LINE_HIGHLIGHT = new Color(0x272A30);
    private static final Color SEARCH_BG = new Color(0x383229);
    private static final Color CURRENT_SEARCH_BG = new Color(0x443E32);

    private Map<Integer, String> errors = Collections.emptyMap();

    private final JTextPane pane = new JTextPane() {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            paintErrorUnderlines(g);
            paintPlaceholder(g);
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            return errorTooltip(event.getPoint());
        }
    };
    private final JScrollPane scroll;
    private final LineNumbers lineNumbers;
    /*
     * Historial propio por instantáneas. No se usa UndoManager: el resaltado cambia la estructura de
     * párrafos y hojas sin registrarlo, y al deshacer las ediciones guardadas dejaban el árbol corrupto
     * (texto duplicado en pantalla). Ver undo() y applySnapshot().
     */
    private static final int MAX_UNDO_STEPS = 300;
    private final List<Snapshot> undoSteps = new ArrayList<>();
    private final List<Snapshot> redoSteps = new ArrayList<>();
    private String committedText = "";
    private boolean restoring;
    private boolean lastChangeKnown;
    private boolean lastChangeWasInsert;
    private boolean lastChangeNewline;
    private int lastChangeEnd;
    private final List<Runnable> changeListeners = new ArrayList<>();
    private final Timer highlightTimer;
    /** Lo editado desde el último resaltado; el resaltado vuelve a analizar solo ese tramo. */
    private final DirtyRange dirty = new DirtyRange();
    /** El próximo resaltado debe cubrir el documento entero: texto nuevo, otro lenguaje o estado desconocido. */
    private boolean fullHighlightPending = true;
    private codebench.engine.Language language = codebench.engine.Language.JAVA;

    private String placeholder = "";
    private Runnable searchVisibilityListener = () -> { };

    private final JPanel searchBar;
    private final JTextField searchField;
    private final JLabel matchCountLabel;
    private final List<int[]> searchMatches = new ArrayList<>();
    private int currentMatchIndex = -1;
    private final Highlighter.HighlightPainter searchPainter =
            new DefaultHighlighter.DefaultHighlightPainter(SEARCH_BG);
    private final Highlighter.HighlightPainter currentMatchPainter =
            new DefaultHighlighter.DefaultHighlightPainter(CURRENT_SEARCH_BG);
    private Object currentMatchTag;

    private static final Highlighter.HighlightPainter LINE_PAINTER = new Highlighter.HighlightPainter() {
        @Override
        public void paint(Graphics g, int p0, int p1, Shape bounds, javax.swing.text.JTextComponent c) {
            try {
                Rectangle2D r = c.modelToView2D(p0);
                if (r != null) {
                    g.setColor(LINE_HIGHLIGHT);
                    g.fillRect(0, (int) r.getY(), c.getWidth(), (int) r.getHeight());
                }
            } catch (BadLocationException ignored) {}
        }
    };
    private Object lineHighlightTag;

    public interface CaretPositionListener {
        void caretMoved(int line, int column);
    }
    private final List<CaretPositionListener> caretPositionListeners = new ArrayList<>();

    public CodeEditor(String initialText) {
        super(new BorderLayout());
        setOpaque(false);

        pane.setFont(Theme.MONO);
        pane.setBackground(Theme.SURFACE);
        pane.setForeground(Theme.TEXT);
        pane.setCaretColor(Theme.ACCENT);
        pane.setSelectionColor(Theme.SELECTION);
        pane.setSelectedTextColor(Theme.TEXT);
        pane.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        scroll = new JScrollPane(pane);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.getViewport().setOpaque(true);

        lineNumbers = new LineNumbers(pane, scroll.getViewport(), () -> errors);
        scroll.setRowHeaderView(lineNumbers);
        scroll.getViewport().addChangeListener((ChangeEvent e) -> lineNumbers.repaint());

        searchField = new JTextField(24);
        searchField.setFont(Theme.UI_SMALL);
        searchField.setBackground(Theme.BACKGROUND);
        searchField.setForeground(Theme.TEXT);
        searchField.setCaretColor(Theme.ACCENT);
        FocusRing.onField(searchField, 2, 6, 2, 6);
        searchField.getAccessibleContext().setAccessibleName(Texts.get("help.search"));
        matchCountLabel = new JLabel("");
        matchCountLabel.setFont(Theme.UI_SMALL);
        matchCountLabel.setForeground(Theme.TEXT_MUTED);
        matchCountLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        searchBar = buildSearchBar();
        searchBar.setVisible(false);

        add(searchBar, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);

        ToolTipManager.sharedInstance().registerComponent(pane);
        ToolTipManager.sharedInstance().registerComponent(lineNumbers);

        highlightTimer = new Timer(HIGHLIGHT_DELAY_MS, e -> highlight());
        highlightTimer.setRepeats(false);

        Document doc = pane.getDocument();
        doc.addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                dirty.inserted(e.getOffset(), e.getLength());
                recordChange(true, e.getOffset(), e.getLength());
                onEdit();
            }
            @Override
            public void removeUpdate(DocumentEvent e) {
                dirty.removed(e.getOffset(), e.getLength());
                recordChange(false, e.getOffset(), e.getLength());
                onEdit();
            }
            @Override
            public void changedUpdate(DocumentEvent e) {}
        });
        pane.addCaretListener((CaretEvent e) -> {
            lineNumbers.repaint();
            updateLineHighlight();
            fireCaretPositionChanged();
        });

        bindKeys();
        setText(initialText);
    }

    public String getText() {
        return pane.getText();
    }

    public void setLanguage(codebench.engine.Language newLanguage) {
        if (newLanguage != null && newLanguage != language) {
            language = newLanguage;
            fullHighlightPending = true;
            highlight();
        }
    }

    public void setText(String text) {
        restoring = true;
        try {
            pane.setText(text.replace("\r\n", "\n").replace('\r', '\n'));
        } finally {
            restoring = false;
        }
        undoSteps.clear();
        redoSteps.clear();
        committedText = pane.getText();
        lastChangeKnown = false;
        pane.setCaretPosition(0);
        fullHighlightPending = true;
        highlight();
        onEdit();
        SwingUtilities.invokeLater(this::updateLineHighlight);
    }

    /** Sin archivo abierto el editor no admite texto: lo que se escribiera no se guardaría en ningún sitio. */
    public void setEditable(boolean editable, String placeholderText) {
        pane.setEditable(editable);
        pane.setFocusable(editable);
        placeholder = placeholderText;
        pane.repaint();
    }

    /** Lleva el cursor a una línea (empezando en 1), la centra y pone el foco en el editor. */
    public void goToLine(int line) {
        Element root = pane.getDocument().getDefaultRootElement();
        Element target = root.getElement(Math.max(0, Math.min(line, root.getElementCount()) - 1));
        pane.setCaretPosition(target.getStartOffset());
        pane.requestFocusInWindow();
        try {
            Rectangle2D r = pane.modelToView2D(target.getStartOffset());
            if (r != null) {
                int height = scroll.getViewport().getHeight();
                pane.scrollRectToVisible(new java.awt.Rectangle(0, (int) r.getY() - height / 2, 1, height));
            }
        } catch (BadLocationException ignored) {
            // La línea se acaba de calcular sobre el mismo documento.
        }
    }

    public void goToFirstError() {
        if (!errors.isEmpty()) {
            goToLine(Collections.min(errors.keySet()));
        }
    }

    public void focusText() {
        pane.requestFocusInWindow();
    }

    private void paintPlaceholder(Graphics g) {
        if (placeholder.isEmpty() || pane.getDocument().getLength() > 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(Theme.UI_FONT);
            g2.setColor(Theme.TEXT_MUTED);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(placeholder, Math.max(8, (pane.getWidth() - fm.stringWidth(placeholder)) / 2),
                    scroll.getViewport().getHeight() / 2);
        } finally {
            g2.dispose();
        }
    }

    public void addChangeListener(Runnable listener) {
        changeListeners.add(listener);
    }

    public void setDiagnostics(Map<Integer, String> lineErrors) {
        errors = lineErrors == null || lineErrors.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(lineErrors));
        pane.repaint();
        lineNumbers.repaint();
    }

    public int getErrorCount() {
        return errors.size();
    }

    // ── Caret position ──────────────────────────────────────────────

    public void addCaretPositionListener(CaretPositionListener l) {
        caretPositionListeners.add(l);
    }

    public int getCaretLine() {
        Element root = pane.getDocument().getDefaultRootElement();
        return root.getElementIndex(pane.getCaretPosition()) + 1;
    }

    public int getCaretColumn() {
        Element root = pane.getDocument().getDefaultRootElement();
        int pos = pane.getCaretPosition();
        int lineIndex = root.getElementIndex(pos);
        return pos - root.getElement(lineIndex).getStartOffset() + 1;
    }

    private void fireCaretPositionChanged() {
        int line = getCaretLine();
        int col = getCaretColumn();
        for (CaretPositionListener l : caretPositionListeners) {
            l.caretMoved(line, col);
        }
    }

    // ── Active line highlight ───────────────────────────────────────

    private void updateLineHighlight() {
        Highlighter hl = pane.getHighlighter();
        if (lineHighlightTag != null) {
            hl.removeHighlight(lineHighlightTag);
            lineHighlightTag = null;
        }
        try {
            Element root = pane.getDocument().getDefaultRootElement();
            int lineIndex = root.getElementIndex(pane.getCaretPosition());
            Element line = root.getElement(lineIndex);
            int start = line.getStartOffset();
            int end = Math.min(line.getEndOffset(), pane.getDocument().getLength());
            lineHighlightTag = hl.addHighlight(start, end, LINE_PAINTER);
        } catch (BadLocationException ignored) {}
    }

    // ── Search ──────────────────────────────────────────────────────

    public void showSearch() {
        searchBar.setVisible(true);
        searchField.requestFocusInWindow();
        searchField.selectAll();
        performSearch(false);
        searchVisibilityListener.run();
    }

    /** Avisa cuando se abre o se cierra el buscador, sea cual sea la vía (botón, atajo o Escape). */
    public void setSearchVisibilityListener(Runnable listener) {
        searchVisibilityListener = listener;
    }

    public void hideSearch() {
        searchBar.setVisible(false);
        clearSearchHighlights();
        searchMatches.clear();
        currentMatchIndex = -1;
        matchCountLabel.setText("");
        pane.requestFocusInWindow();
        searchVisibilityListener.run();
    }

    public void toggleSearch() {
        if (searchBar.isVisible()) {
            hideSearch();
        } else {
            showSearch();
        }
    }

    public boolean isSearchVisible() {
        return searchBar.isVisible();
    }

    public void findNext() {
        if (searchMatches.isEmpty()) return;
        currentMatchIndex = (currentMatchIndex + 1) % searchMatches.size();
        highlightCurrentMatch();
    }

    public void findPrevious() {
        if (searchMatches.isEmpty()) return;
        currentMatchIndex = (currentMatchIndex - 1 + searchMatches.size()) % searchMatches.size();
        highlightCurrentMatch();
    }

    /**
     * Marca las coincidencias. {@code moveCaret} solo es true al escribir en el buscador: si se está
     * escribiendo en el código, llevar el cursor a una coincidencia lo sacaría de donde está.
     */
    private void performSearch(boolean moveCaret) {
        clearSearchHighlights();
        searchMatches.clear();
        currentMatchIndex = -1;

        String query = searchField.getText();
        if (query.isEmpty()) {
            matchCountLabel.setText("");
            return;
        }

        String text;
        try {
            Document doc = pane.getDocument();
            text = doc.getText(0, doc.getLength());
        } catch (BadLocationException e) {
            return;
        }

        String lowerText = text.toLowerCase();
        String lowerQuery = query.toLowerCase();
        Highlighter highlighter = pane.getHighlighter();

        int index = 0;
        while ((index = lowerText.indexOf(lowerQuery, index)) >= 0) {
            try {
                highlighter.addHighlight(index, index + query.length(), searchPainter);
                searchMatches.add(new int[]{index, index + query.length()});
            } catch (BadLocationException ignored) {}
            index += query.length();
        }

        if (!searchMatches.isEmpty()) {
            int caretPos = pane.getCaretPosition();
            currentMatchIndex = 0;
            for (int i = 0; i < searchMatches.size(); i++) {
                if (searchMatches.get(i)[0] >= caretPos) {
                    currentMatchIndex = i;
                    break;
                }
            }
            if (moveCaret) {
                highlightCurrentMatch();
            } else {
                matchCountLabel.setText(String.valueOf(searchMatches.size()));
                // Enter debe ir a esta coincidencia, no saltarla.
                currentMatchIndex--;
            }
        } else {
            matchCountLabel.setText(Texts.get("find.none"));
        }
        matchCountLabel.setForeground(searchMatches.isEmpty() ? Theme.WARNING : Theme.TEXT_MUTED);
    }

    private void highlightCurrentMatch() {
        Highlighter highlighter = pane.getHighlighter();
        if (currentMatchTag != null) {
            highlighter.removeHighlight(currentMatchTag);
            currentMatchTag = null;
        }
        if (currentMatchIndex >= 0 && currentMatchIndex < searchMatches.size()) {
            int[] match = searchMatches.get(currentMatchIndex);
            try {
                currentMatchTag = highlighter.addHighlight(match[0], match[1], currentMatchPainter);
                pane.setCaretPosition(match[0]);
                Rectangle2D r = pane.modelToView2D(match[0]);
                if (r != null) {
                    pane.scrollRectToVisible(r.getBounds());
                }
            } catch (BadLocationException ignored) {}
            matchCountLabel.setText((currentMatchIndex + 1) + "/" + searchMatches.size());
        }
    }

    private void clearSearchHighlights() {
        Highlighter highlighter = pane.getHighlighter();
        for (Highlighter.Highlight h : highlighter.getHighlights()) {
            if (h.getPainter() == searchPainter || h.getPainter() == currentMatchPainter) {
                highlighter.removeHighlight(h);
            }
        }
        currentMatchTag = null;
    }

    private JPanel buildSearchBar() {
        JLabel searchIcon = new JLabel(Texts.get("help.search"));
        searchIcon.setFont(Theme.UI_SMALL);
        searchIcon.setForeground(Theme.TEXT_MUTED);

        ActionButton prevBtn = searchButton("▲", "find.previous", this::findPrevious);
        ActionButton nextBtn = searchButton("▼", "find.next", this::findNext);
        ActionButton closeBtn = searchButton("×", "find.close", this::hideSearch);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) { performSearch(true); }
            @Override
            public void removeUpdate(DocumentEvent e) { performSearch(true); }
            @Override
            public void changedUpdate(DocumentEvent e) {}
        });
        searchField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    hideSearch();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (e.isShiftDown()) findPrevious();
                    else findNext();
                }
            }
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        left.setOpaque(false);
        left.add(searchIcon);
        left.add(searchField);
        left.add(prevBtn);
        left.add(nextBtn);
        left.add(matchCountLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        right.setOpaque(false);
        right.add(closeBtn);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private static ActionButton searchButton(String symbol, String textKey, Runnable action) {
        ActionButton button = new ActionButton(symbol, ActionButton.Style.GHOST);
        button.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        button.setToolTipText(Texts.get(textKey));
        button.getAccessibleContext().setAccessibleName(Texts.get(textKey));
        button.addActionListener(e -> action.run());
        return button;
    }

    // ── Internal ────────────────────────────────────────────────────

    /** Estado del texto antes de un grupo de cambios, y la posición donde empezó el grupo. */
    private static final class Snapshot {
        final String text;
        final int caret;

        Snapshot(String text, int caret) {
            this.text = text;
            this.caret = caret;
        }
    }

    /**
     * Agrupa cambios seguidos del mismo tipo (escribir o borrar de forma contigua) en un solo paso de
     * deshacer. Un salto de línea siempre empieza un grupo nuevo y también cierra el anterior.
     * Guarda el texto anterior solo al empezar un grupo.
     */
    private void recordChange(boolean insert, int offset, int length) {
        if (restoring) {
            return;
        }
        boolean newline = insert && insertedText(offset, length).indexOf('\n') >= 0;
        boolean continues = lastChangeKnown && !lastChangeNewline && !newline && lastChangeWasInsert == insert
                && (insert ? offset == lastChangeEnd : offset == lastChangeEnd || offset == lastChangeEnd - 1);
        if (!continues) {
            undoSteps.add(new Snapshot(committedText, offset));
            if (undoSteps.size() > MAX_UNDO_STEPS) {
                undoSteps.remove(0);
            }
            redoSteps.clear();
        }
        lastChangeKnown = true;
        lastChangeWasInsert = insert;
        lastChangeNewline = newline;
        lastChangeEnd = insert ? offset + length : offset;
        committedText = pane.getText();
    }

    private String insertedText(int offset, int length) {
        try {
            return pane.getDocument().getText(offset, length);
        } catch (BadLocationException e) {
            return "";
        }
    }

    private void undo() {
        if (undoSteps.isEmpty()) {
            return;
        }
        Snapshot previous = undoSteps.remove(undoSteps.size() - 1);
        redoSteps.add(new Snapshot(committedText, pane.getCaretPosition()));
        applySnapshot(previous);
    }

    private void redo() {
        if (redoSteps.isEmpty()) {
            return;
        }
        Snapshot next = redoSteps.remove(redoSteps.size() - 1);
        undoSteps.add(new Snapshot(committedText, pane.getCaretPosition()));
        applySnapshot(next);
    }

    /** Vuelve a un texto guardado. Reconstruye el documento entero: nunca se reaplican ediciones antiguas. */
    private void applySnapshot(Snapshot snapshot) {
        restoring = true;
        try {
            pane.setText(snapshot.text);
        } finally {
            restoring = false;
        }
        committedText = snapshot.text;
        lastChangeKnown = false;
        pane.setCaretPosition(Math.min(snapshot.caret, pane.getDocument().getLength()));
        fullHighlightPending = true;
        highlight();
    }

    private static void guarded(String action, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            AppLog.error("Fallo al " + action + " en el editor", e);
        }
    }

    private void onEdit() {
        if (!errors.isEmpty()) {
            setDiagnostics(null);
        }
        if (searchBar != null && searchBar.isVisible() && !searchField.getText().isEmpty()) {
            SwingUtilities.invokeLater(() -> performSearch(false));
        }
        highlightTimer.restart();
        lineNumbers.updateWidth();
        lineNumbers.repaint();
        for (Runnable listener : changeListeners) {
            listener.run();
        }
    }

    private void paintErrorUnderlines(Graphics g) {
        if (errors.isEmpty()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Theme.ERROR);
            g2.setStroke(new BasicStroke(1.2f));
            Element root = pane.getDocument().getDefaultRootElement();
            for (int line : errors.keySet()) {
                if (line < 1 || line > root.getElementCount()) {
                    continue;
                }
                Rectangle2D[] span = contentSpan(root.getElement(line - 1));
                if (span != null) {
                    drawWave(g2, span[0].getMinX(), span[1].getMaxX(), span[0].getMaxY() - 2);
                }
            }
        } catch (BadLocationException ignored) {
        } finally {
            g2.dispose();
        }
    }

    private Rectangle2D[] contentSpan(Element line) throws BadLocationException {
        int start = line.getStartOffset();
        int end = line.getEndOffset() - 1;
        String text = pane.getDocument().getText(start, Math.max(0, end - start));
        int first = 0;
        while (first < text.length() && Character.isWhitespace(text.charAt(first))) {
            first++;
        }
        int last = text.length();
        while (last > first && Character.isWhitespace(text.charAt(last - 1))) {
            last--;
        }
        if (first >= last) {
            return null;
        }
        Rectangle2D a = pane.modelToView2D(start + first);
        Rectangle2D b = pane.modelToView2D(start + last - 1);
        return a == null || b == null ? null : new Rectangle2D[]{a, b};
    }

    private static void drawWave(Graphics2D g2, double x1, double x2, double y) {
        Path2D.Double path = new Path2D.Double();
        path.moveTo(x1, y);
        boolean up = true;
        for (double x = x1 + 3; x <= x2; x += 3) {
            path.lineTo(x, up ? y - 2 : y);
            up = !up;
        }
        g2.draw(path);
    }

    private String errorTooltip(Point point) {
        int offset = pane.viewToModel2D(point);
        int line = pane.getDocument().getDefaultRootElement().getElementIndex(offset) + 1;
        return tooltipFor(errors, line);
    }

    static String tooltipFor(Map<Integer, String> lineErrors, int line) {
        String message = lineErrors.get(line);
        if (message == null) {
            return null;
        }
        return "<html>" + message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\n", "<br>") + "</html>";
    }

    /** Resalta lo que cambió desde la última vez: el documento entero la primera vez y tras un cambio de texto. */
    private void highlight() {
        StyledDocument doc = (StyledDocument) pane.getDocument();
        if (fullHighlightPending) {
            JavaHighlighter.apply(doc, language);
        } else if (!dirty.isEmpty()) {
            JavaHighlighter.apply(doc, language, dirty.from(), dirty.to());
        } else {
            return;
        }
        fullHighlightPending = false;
        dirty.clear();
        lineNumbers.repaint();
    }

    private void bindKeys() {
        bind("TAB", "cb-tab", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pane.replaceSelection(INDENT);
            }
        });
        bind("ENTER", "cb-enter", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pane.replaceSelection("\n" + leadingIndentOfCurrentLine());
            }
        });
        bind("control V", "cb-paste", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pasteAsPlainText();
            }
        });
        bind("control Z", "cb-undo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                guarded("deshacer", CodeEditor.this::undo);
            }
        });
        bind("control Y", "cb-redo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                guarded("rehacer", CodeEditor.this::redo);
            }
        });
        bind("control shift Z", "cb-redo-shift", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                guarded("rehacer", CodeEditor.this::redo);
            }
        });
        bind("control F", "cb-find", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleSearch();
            }
        });
    }

    private void bind(String keyText, String name, AbstractAction action) {
        pane.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyText), name);
        pane.getActionMap().put(name, action);
    }

    private String leadingIndentOfCurrentLine() {
        try {
            int caret = pane.getCaretPosition();
            Element root = pane.getDocument().getDefaultRootElement();
            int lineStart = root.getElement(root.getElementIndex(caret)).getStartOffset();
            String before = pane.getDocument().getText(lineStart, caret - lineStart);
            int end = 0;
            while (end < before.length() && (before.charAt(end) == ' ' || before.charAt(end) == '\t')) {
                end++;
            }
            return before.substring(0, end);
        } catch (BadLocationException e) {
            return "";
        }
    }

    private void pasteAsPlainText() {
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard()
                    .getData(DataFlavor.stringFlavor);
            String text = String.valueOf(data).replace("\r\n", "\n").replace('\r', '\n');
            pane.replaceSelection(text);
        } catch (Exception ignored) {}
    }

    private static final class LineNumbers extends JComponent {

        private final JTextPane pane;
        private final JViewport viewport;
        private final Supplier<Map<Integer, String>> errors;
        private final Font font = Theme.MONO;
        private int digits;

        LineNumbers(JTextPane pane, JViewport viewport, Supplier<Map<Integer, String>> errors) {
            this.pane = pane;
            this.viewport = viewport;
            this.errors = errors;
            setOpaque(true);
            setBackground(Theme.SURFACE);
            updateWidth();
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int scrollY = viewport.getViewPosition().y;
            int offset = pane.viewToModel2D(new Point(4, event.getY() + scrollY));
            int line = pane.getDocument().getDefaultRootElement().getElementIndex(offset) + 1;
            return tooltipFor(errors.get(), line);
        }

        /** Solo cambia el ancho (y recalcula la disposición) al pasar de 99 a 100 líneas, etc. */
        void updateWidth() {
            int needed = Math.max(2, String.valueOf(lineCount()).length());
            if (needed == digits) {
                return;
            }
            digits = needed;
            FontMetrics fm = getFontMetrics(font);
            setPreferredSize(new Dimension(fm.charWidth('0') * digits + 24, 0));
            revalidate();
        }

        private int lineCount() {
            return pane.getDocument().getDefaultRootElement().getElementCount();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Theme.OUTLINE);
                g2.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());

                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics();
                Element root = pane.getDocument().getDefaultRootElement();
                int caretLine = root.getElementIndex(pane.getCaretPosition());
                int scrollY = viewport.getViewPosition().y;

                // Se empieza en la primera línea visible: recorrerlas todas hacía más lento el final del archivo.
                int first = root.getElementIndex(pane.viewToModel2D(new Point(0, scrollY)));
                for (int i = first; i < root.getElementCount(); i++) {
                    Rectangle2D rect = pane.modelToView2D(root.getElement(i).getStartOffset());
                    if (rect == null) {
                        break;
                    }
                    int y = (int) rect.getY() - scrollY;
                    int h = (int) rect.getHeight();
                    if (y > getHeight()) {
                        break;
                    }
                    if (y + h < 0) {
                        continue;
                    }
                    String number = String.valueOf(i + 1);
                    int x = getWidth() - 10 - fm.stringWidth(number);
                    int baseline = y + (h + fm.getAscent() - fm.getDescent()) / 2;
                    boolean error = errors.get().containsKey(i + 1);
                    if (error) {
                        g2.setColor(Theme.ERROR);
                        g2.fillOval(5, y + h / 2 - 3, 6, 6);
                    }
                    g2.setColor(error ? Theme.ERROR_TEXT : i == caretLine ? Theme.TEXT : Theme.TEXT_MUTED);
                    g2.drawString(number, x, baseline);
                }
            } catch (BadLocationException ignored) {
            } finally {
                g2.dispose();
            }
        }
    }
}
