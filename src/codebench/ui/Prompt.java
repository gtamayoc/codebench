package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Function;

/**
 * Preguntas cortas con el aspecto de la aplicación: pedir un nombre o confirmar un borrado.
 * Los errores se muestran junto al campo mientras se escribe, sin cerrar la ventana.
 */
final class Prompt extends JDialog {

    private static final int WIDTH = 400;

    private String answer;

    private Prompt(Component parent, String title) {
        super(parent instanceof Window ? (Window) parent : SwingUtilities.getWindowAncestor(parent),
                title, Dialog.ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        setResizable(false);
    }

    /**
     * Pide un texto. {@code validator} devuelve el problema del valor, o null si es válido.
     * Devuelve el texto sin espacios alrededor, o null si se cancela.
     */
    static String ask(Component parent, String title, String label, String initial, String okText,
                      Function<String, String> validator) {
        Prompt prompt = new Prompt(parent, title);
        prompt.buildQuestion(label, initial, okText, validator);
        prompt.setVisible(true);
        return prompt.answer;
    }

    /** Confirma una acción que no se puede deshacer. El foco inicial está en Cancelar. */
    static boolean confirm(Component parent, String title, String message, String okText) {
        Prompt prompt = new Prompt(parent, title);
        prompt.buildConfirmation(message, okText);
        prompt.setVisible(true);
        return prompt.answer != null;
    }

    private void buildQuestion(String label, String initial, String okText, Function<String, String> validator) {
        JLabel caption = new JLabel(label);
        caption.setFont(Theme.UI_SMALL);
        caption.setForeground(Theme.TEXT);

        JTextField field = new JTextField(initial);
        field.setFont(Theme.UI_FONT);
        FocusRing.onField(field, 6, 8, 6, 8);
        caption.setLabelFor(field);

        JLabel problem = new JLabel(" ");
        problem.setFont(Theme.UI_SMALL);
        problem.setForeground(Theme.ERROR_TEXT);

        ActionButton ok = new ActionButton(okText, ActionButton.Style.PRIMARY);
        ok.addActionListener(e -> {
            answer = field.getText().trim();
            dispose();
        });
        Runnable check = () -> {
            String text = field.getText().trim();
            String message = text.isEmpty() ? null : validator.apply(text);
            problem.setText(message == null ? " " : message);
            ok.setEnabled(!text.isEmpty() && message == null);
        };
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                check.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                check.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                // El estilo no cambia en un campo de texto simple.
            }
        });
        check.run();

        JPanel body = new JPanel(new BorderLayout(0, 6));
        body.setOpaque(false);
        body.add(caption, BorderLayout.NORTH);
        body.add(field, BorderLayout.CENTER);
        body.add(problem, BorderLayout.SOUTH);
        finish(body, ok, field);
        // Al renombrar se selecciona solo el nombre: lo habitual es conservar la extensión.
        int dot = initial.lastIndexOf('.');
        field.select(0, dot > 0 ? dot : initial.length());
    }

    private void buildConfirmation(String message, String okText) {
        JTextArea text = new JTextArea(message);
        text.setFont(Theme.UI_FONT);
        text.setForeground(Theme.TEXT);
        text.setOpaque(false);
        text.setEditable(false);
        text.setFocusable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setBorder(null);
        text.setSize(new Dimension(WIDTH - 34, 1));

        ActionButton ok = new ActionButton(okText, ActionButton.Style.STOP);
        ok.addActionListener(e -> {
            answer = "";
            dispose();
        });
        finish(text, ok, null);
    }

    private void finish(JComponent body, ActionButton ok, JComponent field) {
        ActionButton cancel = new ActionButton(Texts.get("action.cancel"), ActionButton.Style.GHOST);
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(ok);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));
        content.add(body, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        root.add(Dialogs.header(this, getTitle()), BorderLayout.NORTH);
        root.add(content, BorderLayout.CENTER);
        setContentPane(root);

        Dialogs.closeOnEscape(this);
        Dialogs.onKey(cancel, JComponent.WHEN_FOCUSED, "ENTER", cancel::doClick);
        Dialogs.onKey(ok, JComponent.WHEN_FOCUSED, "ENTER", ok::doClick);
        if (field != null) {
            getRootPane().setDefaultButton(ok);
        }
        JComponent initialFocus = field == null ? cancel : field;
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                initialFocus.requestFocusInWindow();
            }
        });
        pack();
        setSize(WIDTH, getPreferredSize().height);
        setLocationRelativeTo(getOwner());
    }
}
