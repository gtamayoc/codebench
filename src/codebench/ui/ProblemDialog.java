package codebench.ui;

import codebench.i18n.Texts;
import codebench.storage.*;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/** Un solo borrador para problema en blanco, texto pegado, archivo local, URL y enlace de LeetCode. */
public final class ProblemDialog extends JDialog {
    private final ProblemPanel panel = new ProblemPanel();
    private final SessionStore store;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private Session draft = Session.blank("");
    private Session chosen;
    private long revision;
    private boolean titleGuessed;
    private CompletableFuture<Session> download;
    private final JLabel status = new JLabel(" ");
    private final JLabel missing = new JLabel(" ");
    private final JTextField link = new JTextField(28);
    private final JButton stop = new JButton(Texts.get("action.stop"));
    private final JButton retry = new JButton(Texts.get("leet.retryButton"));
    private final JButton create = new JButton(Texts.get("leet.create"));
    private final JButton original = new JButton(Texts.get("leet.openOriginal"));

    private ProblemDialog(Window parent, SessionStore store) {
        super(parent, Texts.get("leet.new"), ModalityType.APPLICATION_MODAL);
        this.store = store;
        panel.onChange(() -> {
            revision++;
            refreshMissing();
        });
        panel.load(draft);

        JPanel actions = new JPanel(new BorderLayout(4, 4));
        JPanel sources = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JPanel downloadActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        JButton blank = new JButton(Texts.get("leet.blank"));
        JButton sample = new JButton(Texts.get("leet.sample"));
        JButton file = new JButton(Texts.get("leet.file"));
        JButton paste = new JButton(Texts.get("leet.paste"));
        JButton load = new JButton(Texts.get("leet.url"));
        stop.setEnabled(false);
        retry.setEnabled(false);
        sources.add(blank);
        sources.add(sample);
        sources.add(file);
        sources.add(paste);
        downloadActions.add(load);
        downloadActions.add(stop);
        downloadActions.add(retry);
        JPanel downloadRow = new JPanel(new BorderLayout(4, 0));
        link.getAccessibleContext().setAccessibleName(Texts.get("leet.origin"));
        downloadRow.add(link, BorderLayout.CENTER);
        downloadRow.add(downloadActions, BorderLayout.EAST);
        actions.add(sources, BorderLayout.NORTH);
        actions.add(downloadRow, BorderLayout.SOUTH);
        actions.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        blank.addActionListener(e -> replace(Session.blank(""), ""));
        sample.addActionListener(e -> replace(Session.createNew(Texts.get("leet.sample"), System.currentTimeMillis()), ""));
        file.addActionListener(e -> openFile());
        paste.addActionListener(e -> pasteText());
        load.addActionListener(e -> loadUrl());
        retry.addActionListener(e -> loadUrl());
        stop.addActionListener(e -> cancelDownload());
        create.addActionListener(e -> createSession());
        original.addActionListener(e -> openOriginal());

        JButton cancel = new JButton(Texts.get("action.cancel"));
        cancel.addActionListener(e -> dispose());
        JPanel texts = new JPanel(new GridLayout(0, 1));
        texts.add(status);
        texts.add(missing);
        JPanel buttons = new JPanel();
        buttons.add(original);
        buttons.add(cancel);
        buttons.add(create);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(texts, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.SOUTH);

        add(actions, BorderLayout.NORTH);
        add(panel, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        Dialogs.closeOnEscape(this);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(680, 480));
        setSize(780, 500);
        setLocationRelativeTo(parent);
        refreshMissing();
    }

    /** Sustituye el borrador. Solo se usa el origen de la fuente si la ficha no trae el suyo. */
    private void replace(Session next, String origin) {
        if (next.origin.isEmpty()) {
            next.origin = origin;
        }
        draft = next;
        titleGuessed = false;
        revision++;
        panel.load(draft);
        status.setText(Texts.get("leet.review"));
        refreshMissing();
    }

    /** Lista de lo que falta por completar antes de crear la sesión; no bloquea nada. */
    private void refreshMissing() {
        List<String> gaps = new ArrayList<>();
        if (draft.statement.trim().isEmpty()) {
            gaps.add(Texts.get("leet.missingStatement"));
        }
        if (draft.signature == null) {
            gaps.add(Texts.get("leet.missingSignature"));
        }
        if (draft.getCases().isEmpty()) {
            gaps.add(Texts.get("leet.missingExamples"));
        }
        missing.setText(gaps.isEmpty() ? " " : Texts.format("leet.missing", String.join(", ", gaps)));
        original.setEnabled(!draft.origin.isEmpty());
    }

    private void openFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            replace(ProblemFiles.importProblem(Files.readString(chooser.getSelectedFile().toPath())), draft.origin);
        } catch (Exception ex) {
            status.setText(ex.getMessage());
        }
    }

    /** Añade el texto del portapapeles al enunciado; lo escrito antes se conserva. */
    private void pasteText() {
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (!(data instanceof String) || ((String) data).trim().isEmpty()) {
                status.setText(Texts.get("leet.pasteEmpty"));
                return;
            }
            panel.appendStatement((String) data);
            status.setText(Texts.get("leet.review"));
        } catch (Exception ex) {
            status.setText(Texts.get("leet.pasteEmpty"));
        }
    }

    private void loadUrl() {
        URI uri;
        try {
            uri = URI.create(link.getText().trim());
        } catch (IllegalArgumentException ex) {
            status.setText(Texts.get("leet.fetchInvalidUrl"));
            return;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            status.setText(Texts.get("leet.fetchInvalidUrl"));
            return;
        }
        cancelDownload();
        if ("leetcode.com".equalsIgnoreCase(uri.getHost())) {
            openLeetCode(uri);
            return;
        }
        final long requestRevision = revision;
        setDownloading(true);
        status.setText(Texts.get("leet.loading"));
        download = ProblemFiles.fetchAsync(client, uri);
        download.whenComplete((session, error) ->
                SwingUtilities.invokeLater(() -> finishDownload(requestRevision, session, error)));
    }

    /** Respuesta de la descarga: si la ficha cambió después de pedirla, la respuesta se descarta. */
    private void finishDownload(long requestRevision, Session session, Throwable error) {
        if (requestRevision != revision || !isDisplayable()) {
            return;
        }
        setDownloading(false);
        if (error == null) {
            replace(session, draft.origin);
            return;
        }
        retry.setEnabled(true);
        status.setText(reasonText(error) + " " + Texts.get("leet.retry"));
    }

    private void setDownloading(boolean active) {
        stop.setEnabled(active);
        retry.setEnabled(false);
    }

    private void cancelDownload() {
        revision++;
        if (download != null) {
            download.cancel(true);
            download = null;
            status.setText(Texts.get("leet.fetchCancelled"));
        }
        setDownloading(false);
    }

    /** Enlace de problema de LeetCode: reanuda una sesión existente o propone un borrador. Sin red. */
    private void openLeetCode(URI uri) {
        String origin;
        try {
            origin = ProblemFiles.canonicalLeetCode(uri.toString());
        } catch (IllegalArgumentException ex) {
            status.setText(ex.getMessage());
            return;
        }
        List<Session> saved = new ArrayList<>();
        for (Session s : store.list()) {
            if (origin.equals(s.origin)) {
                saved.add(s);
            }
        }
        if (!saved.isEmpty()) {
            List<String> labels = new ArrayList<>();
            for (Session s : saved) {
                labels.add(s.getName() + " · " + new java.util.Date(s.getUpdatedAt()));
            }
            JList<String> list = new JList<>(labels.toArray(new String[0]));
            list.setSelectedIndex(0);
            int choice = JOptionPane.showOptionDialog(this, new JScrollPane(list), Texts.get("leet.existing"),
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                    new Object[]{Texts.get("leet.resume"), Texts.get("leet.newPractice"), Texts.get("action.cancel")},
                    Texts.get("leet.resume"));
            if (choice == 0) {
                chosen = saved.get(Math.max(0, list.getSelectedIndex()));
                dispose();
                return;
            }
            if (choice != 1) {
                return;
            }
        }
        draft.origin = origin;
        if (draft.getName().trim().isEmpty()) {
            draft.setName(uri.getPath().split("/")[2].replace('-', ' '));
            titleGuessed = true;
        }
        revision++;
        panel.load(draft);
        status.setText((titleGuessed ? Texts.get("leet.titleGuessed") + " " : "")
                + (draft.statement.trim().isEmpty() ? Texts.get("leet.pasteStatement") : ""));
        refreshMissing();
    }

    private void createSession() {
        try {
            panel.validateDraft();
        } catch (RuntimeException ex) {
            status.setText(ex.getMessage());
            return;
        }
        create.setEnabled(false);
        if (store.save(draft)) {
            chosen = draft;
            dispose();
        } else {
            status.setText(Texts.get("status.saveFailed"));
            create.setEnabled(true);
        }
    }

    private void openOriginal() {
        try {
            Desktop.getDesktop().browse(URI.create(draft.origin));
        } catch (Exception ex) {
            status.setText(ex.getMessage());
        }
    }

    /** Explica el motivo de un fallo de descarga en español o inglés, según la interfaz. */
    private static String reasonText(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof ProblemFiles.FetchException) {
            ProblemFiles.FetchException fetch = (ProblemFiles.FetchException) cause;
            switch (fetch.getReason()) {
                case HTML:
                    return Texts.get("leet.fetchHtml");
                case HTTP:
                    return Texts.format("leet.fetchHttp", fetch.getMessage());
                case INCOMPATIBLE:
                    return Texts.get("leet.fetchIncompatible");
                case INVALID:
                    return Texts.format("leet.fetchInvalid", fetch.getMessage());
                default:
                    return Texts.format("leet.fetchNetwork", fetch.getMessage());
            }
        }
        return Texts.format("leet.fetchNetwork", String.valueOf(cause.getMessage()));
    }

    @Override
    public void dispose() {
        cancelDownload();
        super.dispose();
    }

    public static Session choose(Window owner, SessionStore store) {
        ProblemDialog dialog = new ProblemDialog(owner, store);
        dialog.setVisible(true);
        return dialog.chosen;
    }
}
