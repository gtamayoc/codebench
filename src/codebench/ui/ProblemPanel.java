package codebench.ui;

import codebench.engine.ProblemSignature;
import codebench.i18n.Texts;
import codebench.notes.Markdown;
import codebench.storage.Session;
import javax.swing.*;
import javax.swing.event.*;
import javax.swing.plaf.metal.MetalTabbedPaneUI;
import java.awt.*;
import java.util.Arrays;

/** Editable problem and personal notes; each text has its own Markdown preview. */
public final class ProblemPanel extends JPanel {
    /** Relleno horizontal de cada pestaña: lo justo para que las cuatro quepan en una fila a 300 px. */
    private static final int TAB_PAD = 6;

    private final JTextField title = new JTextField();
    private final JTextField origin = new JTextField();
    private final JTextArea statement = new JTextArea();
    private final JTextArea constraints = new JTextArea();
    private final JTextArea notes = new JTextArea();
    private final JTextArea signature = new JTextArea();
    private Session owner;
    private boolean loading;
    private Runnable changed = () -> {};
    private final JLabel signatureStatus = new JLabel();
    private final PreviewPane statementPane = new PreviewPane(statement);
    private final PreviewPane constraintsPane = new PreviewPane(constraints);
    private final PreviewPane notesPane = new PreviewPane(notes);

    public ProblemPanel() {
        super(new BorderLayout(4, 4));
        setBackground(Theme.SURFACE);
        JPanel fields = new JPanel(new GridLayout(0, 1, 4, 4));
        fields.add(new JLabel(Texts.get("leet.title")));
        fields.add(title);
        fields.add(new JLabel(Texts.get("leet.origin")));
        fields.add(origin);
        add(fields, BorderLayout.NORTH);
        // Una sola fila de pestañas: la vista previa es un alternador dentro de cada texto, no una pestaña más.
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.setUI(new CompactTabs());
        tabs.addTab(Texts.get("leet.statement"), statementPane);
        tabs.addTab(Texts.get("leet.constraints"), constraintsPane);
        tabs.addTab(Texts.get("leet.notes"), notesPane);
        JPanel signaturePane = new JPanel(new BorderLayout(4, 4));
        JTextArea help = new JTextArea("nums: int[]\ntarget: int\n-> int[]\n\n"
                + Texts.get("leet.signatureHelp"));
        help.setEditable(false);
        help.setLineWrap(true);
        help.setWrapStyleWord(true);
        signaturePane.add(help, BorderLayout.NORTH);
        signaturePane.add(scroll(signature), BorderLayout.CENTER);
        signaturePane.add(signatureStatus, BorderLayout.SOUTH);
        tabs.addTab(Texts.get("leet.signature"), signaturePane);
        add(tabs, BorderLayout.CENTER);
        for (javax.swing.text.JTextComponent field : Arrays.asList(title, origin, statement, constraints, notes, signature)) {
            field.setFont(Theme.UI_FONT);
            field.setBackground(Theme.SURFACE);
            field.setForeground(Theme.TEXT);
            field.setCaretColor(Theme.ACCENT);
            field.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { edited(); }
                public void removeUpdate(DocumentEvent e) { edited(); }
                public void changedUpdate(DocumentEvent e) {}
            });
        }
        title.getAccessibleContext().setAccessibleName(Texts.get("leet.title"));
        origin.getAccessibleContext().setAccessibleName(Texts.get("leet.origin"));
        statement.getAccessibleContext().setAccessibleName(Texts.get("leet.statement"));
        notes.getAccessibleContext().setAccessibleName(Texts.get("leet.notes"));
        signature.getAccessibleContext().setAccessibleName(Texts.get("leet.signature"));
    }

    /** Pestañas con menos relleno horizontal que el predeterminado, para que no se envuelvan en dos filas. */
    private static final class CompactTabs extends MetalTabbedPaneUI {
        @Override
        protected void installDefaults() {
            super.installDefaults();
            tabInsets = new Insets(tabInsets.top, TAB_PAD, tabInsets.bottom, TAB_PAD);
        }
    }

    /** Un texto con su vista previa Markdown: un alternador arriba cambia entre escribir y leer lo escrito. */
    private static final class PreviewPane extends JPanel {
        private final JToggleButton toggle = new JToggleButton(Texts.get("leet.preview"));
        private final CardLayout cards = new CardLayout();
        private final JPanel body = new JPanel(cards);
        private final JEditorPane view = new JEditorPane("text/html", "");

        PreviewPane(JTextArea area) {
            super(new BorderLayout(4, 4));
            view.setEditable(false);
            body.add(scroll(area), "edit");
            body.add(new JScrollPane(view), "preview");
            toggle.addActionListener(e -> {
                if (toggle.isSelected()) {
                    view.setText(Markdown.toHtml(area.getText()));
                }
                cards.show(body, toggle.isSelected() ? "preview" : "edit");
            });
            add(toggle, BorderLayout.NORTH);
            add(body, BorderLayout.CENTER);
        }

        /** Vuelve a escribir: lo que se leía era de la sesión anterior. */
        void reset() {
            toggle.setSelected(false);
            cards.show(body, "edit");
        }
    }

    /** Añade texto al enunciado sin borrar lo que ya estaba escrito. */
    public void appendStatement(String text) {
        String current = statement.getText();
        statement.setText(current.trim().isEmpty() ? text : current + "\n\n" + text);
    }

    private static JScrollPane scroll(JTextArea area) {
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return new JScrollPane(area);
    }

    public void onChange(Runnable action) { changed = action; }

    private void edited() {
        if (loading || owner == null) return;
        owner.setName(title.getText());
        owner.origin = origin.getText();
        owner.statement = statement.getText();
        owner.constraints = constraints.getText();
        owner.notes = notes.getText();
        try {
            owner.signature = parseSignature(signature.getText());
            signatureStatus.setText("");
        } catch (RuntimeException ex) {
            signatureStatus.setText(ex.getMessage());
        }
        changed.run();
    }

    public void load(Session session) {
        loading = true;
        owner = session;
        title.setText(session.getName());
        origin.setText(session.origin);
        statement.setText(session.statement);
        constraints.setText(session.constraints);
        notes.setText(session.notes);
        StringBuilder text = new StringBuilder();
        if (session.signature != null) {
            for (int i = 0; i < session.signature.names.size(); i++)
                text.append(session.signature.names.get(i)).append(": ").append(session.signature.types.get(i)).append('\n');
            text.append("-> ").append(session.signature.returns);
            if (session.signature.observedArgument >= 0)
                text.append("\nobserve ").append(session.signature.names.get(session.signature.observedArgument));
        }
        signature.setText(text.toString());
        signatureStatus.setText("");
        statementPane.reset();
        constraintsPane.reset();
        notesPane.reset();
        loading = false;
    }

    public void validateDraft() {
        owner.signature = parseSignature(signature.getText());
        if (title.getText().trim().isEmpty()) throw new IllegalArgumentException(Texts.get("leet.titleMissing"));
    }

    private static ProblemSignature parseSignature(String text) {
        if (text.trim().isEmpty()) return null;
        ProblemSignature result = new ProblemSignature();
        String observed = null;
        for (String line : text.split("\\R")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("->")) result.returns = line.substring(2).trim();
            else if (line.startsWith("observe ")) observed = line.substring(8).trim();
            else {
                String[] pair = line.split(":", 2);
                if (pair.length != 2) throw new IllegalArgumentException(Texts.get("leet.signature"));
                result.names.add(pair[0].trim());
                result.types.add(pair[1].trim());
            }
        }
        if (observed != null) {
            result.observedArgument = result.names.indexOf(observed);
            if (result.observedArgument < 0) throw new IllegalArgumentException(observed);
        }
        result.validate();
        return result;
    }
}
