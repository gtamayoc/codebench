package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.Session;
import codebench.storage.SessionStore;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Lista de sesiones recientes (sección 2.5 del PRD). Permite abrir, crear o borrar una sesión.
 * Es modal: {@link #choose} devuelve la sesión elegida, o null si se cancela.
 */
public final class SessionsDialog extends JDialog {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final SessionStore store;
    private final DefaultListModel<Session> model = new DefaultListModel<>();
    private final ChoiceList<Session> list = new ChoiceList<>(model, Texts.get("sessions.empty"),
            Session::getName, SessionsDialog::describe, this::openSelected);
    private final ActionButton openButton = new ActionButton(Texts.get("action.open"), ActionButton.Style.PRIMARY);
    private final ActionButton deleteButton = new ActionButton(Texts.get("action.delete"), ActionButton.Style.GHOST);
    private Session chosen;

    private SessionsDialog(Frame owner, SessionStore store) {
        super(owner, Texts.get("sessions.windowTitle"), true);
        this.store = store;
        setUndecorated(true);

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        scroll.getViewport().setBackground(Theme.SURFACE);

        ActionButton create = new ActionButton(Texts.get("action.newSession"), ActionButton.Style.GHOST);
        openButton.addActionListener(e -> openSelected());
        create.addActionListener(e -> createNew());
        deleteButton.addActionListener(e -> deleteSelected());
        list.addListSelectionListener(e -> updateActions());
        Dialogs.onKey(list, JComponent.WHEN_FOCUSED, "DELETE", this::deleteSelected);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 4));
        buttons.add(deleteButton);
        buttons.add(create);
        buttons.add(openButton);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        root.add(Dialogs.header(this, Texts.get("sessions.header")), BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);

        Dialogs.closeOnEscape(this);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                (model.isEmpty() ? create : list).requestFocusInWindow();
            }
        });

        setMinimumSize(new Dimension(520, 380));
        setSize(560, 420);
        setLocationRelativeTo(owner);
        for (Session s : store.list()) {
            model.addElement(s);
        }
        list.setSelectedIndex(model.isEmpty() ? -1 : 0);
        updateActions();
    }

    /** Muestra la lista y devuelve la sesión elegida, o null si se cierra sin elegir. */
    public static Session choose(Frame owner, SessionStore store) {
        SessionsDialog dialog = new SessionsDialog(owner, store);
        dialog.setVisible(true);
        return dialog.chosen;
    }

    private void updateActions() {
        boolean any = list.getSelectedValue() != null;
        openButton.setEnabled(any);
        deleteButton.setEnabled(any);
    }

    private void openSelected() {
        Session selected = list.getSelectedValue();
        if (selected != null) {
            chosen = selected;
            dispose();
        }
    }

    private void createNew() {
        Session created = ProblemDialog.choose(this, store);
        if (created != null) {
            chosen = created;
            dispose();
        }
    }

    private void deleteSelected() {
        int index = list.getSelectedIndex();
        if (index < 0) {
            return;
        }
        Session selected = model.get(index);
        if (Prompt.confirm(this, Texts.get("sessions.deleteTitle"),
                Texts.format("sessions.deleteQuestion", selected.getName()), Texts.get("action.delete"))) {
            store.delete(selected.getId());
            // Solo se quita esa fila; la selección pasa a la siguiente para poder seguir con el teclado.
            model.remove(index);
            list.setSelectedIndex(Math.min(index, model.size() - 1));
            updateActions();
        }
    }

    /** Fecha de la última modificación y resumen. */
    private static String describe(Session s) {
        String when = LocalDateTime.ofInstant(Instant.ofEpochMilli(s.getUpdatedAt()), ZoneId.systemDefault())
                .format(DATE);
        int versions = s.getVersions().size();
        return Texts.format("sessions.meta", when, s.getCases().size(),
                Texts.format(versions == 1 ? "version.one" : "version.many", versions));
    }
}
