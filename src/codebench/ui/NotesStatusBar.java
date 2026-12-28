package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/**
 * Barra de estado al pie de Notas: «N palabras · N caracteres · estado». El estado va en texto, no solo en color.
 * Colores de {@link NotesPalette}.
 */
final class NotesStatusBar extends JPanel {

    private final JLabel label = new JLabel("");

    NotesStatusBar() {
        super(new BorderLayout());
        label.setFont(Theme.UI_SMALL);
        label.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        add(label, BorderLayout.WEST);
        setPalette(NotesPalette.DARK);
    }

    void setText(String text) {
        label.setText(text);
    }

    String text() {
        return label.getText();
    }

    void setPalette(NotesPalette next) {
        setBackground(next.bg());
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, next.rule()));
        label.setForeground(next.muted());
    }
}
