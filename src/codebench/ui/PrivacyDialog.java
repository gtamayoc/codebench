package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;

/**
 * Ventana de privacidad: explica que todo es local, qué se guarda, dónde y cómo borrarlo.
 * Solo muestra texto; no tiene acciones de red ni de cuenta.
 */
public final class PrivacyDialog extends JDialog {

    private PrivacyDialog(Frame owner) {
        super(owner, Texts.get("privacy.title"), true);
        setUndecorated(true);

        JPanel header = Dialogs.header(this, Texts.get("privacy.title"));

        JLabel body = new JLabel(Texts.get("privacy.body"));
        body.setFont(Theme.UI_FONT);
        body.setForeground(Theme.TEXT);
        body.setVerticalAlignment(javax.swing.SwingConstants.TOP);
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 8, 18));
        content.add(body, BorderLayout.NORTH);

        ActionButton close = new ActionButton(Texts.get("privacy.close"), ActionButton.Style.PRIMARY);
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setBackground(Theme.BACKGROUND);
        footer.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        footer.add(close);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(header, BorderLayout.NORTH);
        root.add(content, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);
        Dialogs.closeOnEscape(this);
        getRootPane().setDefaultButton(close);
        setMinimumSize(new Dimension(520, 420));
        pack();
        setLocationRelativeTo(owner);
    }

    /** Muestra la ventana de privacidad (modal). */
    public static void show(Frame owner) {
        new PrivacyDialog(owner).setVisible(true);
    }
}
