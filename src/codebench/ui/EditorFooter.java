package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;

/**
 * Pie del editor de Leet: estado de la última compilación, botón al primer error y posición del cursor. No muestra
 * constantes sin función (sangría, codificación, fin de línea): lo que no se puede cambiar no ocupa sitio.
 */
final class EditorFooter extends JPanel {

    private static final int HEIGHT = 24;

    private final JLabel compileStatus = label("");
    private final ActionButton errorButton = new ActionButton("", ActionButton.Style.GHOST);
    private final JLabel caret = label(caretText(1, 1));

    EditorFooter(Runnable firstError) {
        super(new BorderLayout());
        compileStatus.setIconTextGap(6);
        errorButton.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        errorButton.setToolTipText(Texts.get("tooltip.firstError"));
        errorButton.addActionListener(e -> firstError.run());

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(compileStatus);
        left.add(errorButton);
        setStatus(StateIcon.IDLE, Texts.get("editor.notCompiled"), 0);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(caret);

        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.OUTLINE));
        setPreferredSize(new Dimension(0, HEIGHT));
        add(Dialogs.centered(left), BorderLayout.WEST);
        add(Dialogs.centered(right), BorderLayout.EAST);
    }

    /** Resultado de la última compilación y, si hay errores, el botón que lleva al primero. */
    void setStatus(StateIcon icon, String text, int errors) {
        if (compileStatus.getIcon() == icon && text.equals(compileStatus.getText())
                && errorButton.isVisible() == errors > 0) {
            return;
        }
        compileStatus.setIcon(icon);
        compileStatus.setText(text);
        compileStatus.setForeground(icon.color());
        errorButton.setText(Texts.format(errors == 1 ? "editor.errorOne" : "editor.errorMany",
                String.valueOf(errors)));
        errorButton.setVisible(errors > 0);
    }

    void setCaret(int line, int column) {
        caret.setText(caretText(line, column));
    }

    private static String caretText(int line, int column) {
        return "Ln " + line + ", Col " + column;
    }

    private static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.UI_SMALL);
        label.setForeground(Theme.TEXT_MUTED);
        return label;
    }
}
