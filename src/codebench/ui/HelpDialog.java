package codebench.ui;

import codebench.help.HelpBook;
import codebench.help.HelpSearch;
import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.util.List;

/**
 * Ayuda con búsqueda: a la izquierda, el cuadro de búsqueda y la lista de temas o coincidencias;
 * a la derecha, la página. Funciona sin Internet: lee las páginas de la carpeta ayuda.
 */
public final class HelpDialog extends JDialog {

    /** Una fila de la lista: un tema, con el fragmento de la coincidencia si hay búsqueda. */
    private static final class Entry {
        final HelpBook.Topic topic;
        final String snippet;

        Entry(HelpBook.Topic topic, String snippet) {
            this.topic = topic;
            this.snippet = snippet;
        }
    }

    private final HelpBook book;
    private final JTextField search = new JTextField();
    private final DefaultListModel<Entry> entries = new DefaultListModel<>();
    private final JList<Entry> list = new JList<>(entries);
    private final JEditorPane page = new JEditorPane();
    private final JLabel status = new JLabel(" ");

    private HelpDialog(Frame owner, HelpBook book) {
        super(owner, Texts.get("help.title"), true);
        this.book = book;
        setUndecorated(true);

        JPanel header = Dialogs.header(this, Texts.get("help.title"));

        // Columna izquierda: búsqueda, resultados y estado.
        styleField(search);
        search.getAccessibleContext().setAccessibleName(Texts.get("help.search"));
        JLabel searchLabel = new JLabel(Texts.get("help.search"));
        searchLabel.setFont(Theme.UI_SMALL);
        searchLabel.setForeground(Theme.TEXT_MUTED);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });
        // Enter abre el tema seleccionado (el primero de la lista tras buscar).
        search.addActionListener(e -> showSelected());
        JPanel searchBox = new JPanel(new BorderLayout(0, 4));
        searchBox.setOpaque(false);
        searchBox.add(searchLabel, BorderLayout.NORTH);
        searchBox.add(search, BorderLayout.CENTER);

        list.setCellRenderer(new EntryRenderer());
        list.setBackground(Theme.SURFACE);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName(Texts.get("help.topics"));
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        JScrollPane listScroll = new JScrollPane(list);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        listScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        listScroll.getViewport().setBackground(Theme.SURFACE);

        status.setFont(Theme.UI_SMALL);
        status.setForeground(Theme.TEXT_MUTED);

        JPanel left = new JPanel(new BorderLayout(0, 10));
        left.setOpaque(false);
        left.setPreferredSize(new Dimension(300, 0));
        left.add(searchBox, BorderLayout.NORTH);
        left.add(listScroll, BorderLayout.CENTER);
        left.add(status, BorderLayout.SOUTH);

        // Columna derecha: la página, con estilos oscuros.
        HTMLEditorKit kit = new HTMLEditorKit();
        StyleSheet css = kit.getStyleSheet();
        css.addRule("body { color: #F2F2F7; background-color: #2C2C2E; font-family: Segoe UI; font-size: 11pt; }");
        css.addRule("h1 { color: #F2F2F7; font-size: 18pt; }");
        css.addRule("h2 { color: #64D2FF; font-size: 13pt; }");
        css.addRule("th { color: #AEAEB2; text-align: left; }");
        css.addRule("a { color: #64D2FF; }");
        css.addRule("code, pre { font-family: Consolas; }");
        css.addRule("pre { background-color: #1C1C1E; color: #F2F2F7; }");
        page.setEditorKit(kit);
        page.setEditable(false);
        page.setBackground(Theme.SURFACE);
        page.setForeground(Theme.TEXT);
        page.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                HelpBook.Topic topic = book.byFile(e.getDescription());
                if (topic != null) {
                    showTopic(topic);
                }
            }
        });
        JScrollPane pageScroll = new JScrollPane(page);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getViewport().setBackground(Theme.SURFACE);

        JPanel content = new JPanel(new BorderLayout(16, 0));
        content.setBackground(Theme.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        content.add(left, BorderLayout.WEST);
        content.add(pageScroll, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(header, BorderLayout.NORTH);
        root.add(content, BorderLayout.CENTER);
        setContentPane(root);

        // Escape cierra la ayuda.
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "cb-help-close");
        getRootPane().getActionMap().put("cb-help-close", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });

        if (book.isMissing()) {
            search.setEnabled(false);
            status.setText(Texts.get("help.missing"));
            page.setText("<html><body><p>" + escape(Texts.get("help.missing")) + "</p></body></html>");
        } else {
            refresh();
        }
    }

    /** Abre la ayuda y espera a que se cierre (modal, como los demás diálogos). */
    public static void show(Frame owner) {
        HelpDialog dialog = new HelpDialog(owner, HelpBook.loadDefault());
        dialog.setSize(1000, 640);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    /** Rellena la lista: todos los temas si no hay búsqueda, o las coincidencias si la hay. */
    private void refresh() {
        entries.clear();
        String query = search.getText().trim();
        if (query.isEmpty()) {
            for (HelpBook.Topic topic : book.getTopics()) {
                entries.addElement(new Entry(topic, null));
            }
            status.setText(" ");
        } else {
            List<HelpSearch.Hit> hits = HelpSearch.search(book.getTopics(), query);
            for (HelpSearch.Hit hit : hits) {
                entries.addElement(new Entry(hit.getTopic(), hit.getSnippet()));
            }
            status.setText(hits.isEmpty()
                    ? Texts.format("help.noResults", query)
                    : Texts.format("help.matches", String.valueOf(hits.size())));
        }
        if (!entries.isEmpty()) {
            list.setSelectedIndex(0);
        } else if (query.isEmpty()) {
            page.setText("");
        } else {
            page.setText("<html><body><p>" + escape(Texts.format("help.noResults", query)) + "</p></body></html>");
        }
    }

    private void showSelected() {
        Entry entry = list.getSelectedValue();
        if (entry != null) {
            showTopic(entry.topic);
        }
    }

    private void showTopic(HelpBook.Topic topic) {
        page.setText(topic.getHtml());
        page.setCaretPosition(0);
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void styleField(JTextField field) {
        field.setFont(Theme.UI_SMALL);
        field.setBackground(Theme.SURFACE_HIGH);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.ACCENT);
        field.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
    }

    /** Fila de la lista: título y, si hay búsqueda, un fragmento del texto. */
    private static final class EntryRenderer extends JPanel implements ListCellRenderer<Entry> {

        private final JLabel title = new JLabel();
        private final JLabel snippet = new JLabel();

        EntryRenderer() {
            super(new BorderLayout(0, 3));
            setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
            title.setFont(Theme.UI_FONT);
            snippet.setFont(Theme.UI_SMALL);
            add(title, BorderLayout.NORTH);
            add(snippet, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Entry> list, Entry value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            title.setText(value.topic.getTitle());
            title.setForeground(isSelected ? Theme.ACCENT_TEXT : Theme.TEXT);
            snippet.setVisible(value.snippet != null);
            if (value.snippet != null) {
                // El HTML del fragmento lleva el color de fondo de la fila, para que no quede un recuadro distinto.
                String hex = isSelected ? "#1E3A5C" : "#2C2C2E";
                snippet.setText("<html><body style='width: 210px; background-color: " + hex + "'>"
                        + escape(value.snippet) + "</body></html>");
                snippet.setForeground(Theme.TEXT_MUTED);
            }
            // El fragmento pinta su propio fondo: debe ser el mismo de la fila, o queda un recuadro distinto.
            java.awt.Color background = isSelected ? Theme.SELECTION : Theme.SURFACE;
            setBackground(background);
            snippet.setOpaque(true);
            snippet.setBackground(background);
            setOpaque(true);
            return this;
        }
    }
}
