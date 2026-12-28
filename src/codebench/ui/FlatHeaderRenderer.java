package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.Component;

/**
 * Renderizador de cabecera de tabla: plano, sin relieve, alineado con el tema.
 */
final class FlatHeaderRenderer extends JLabel implements TableCellRenderer {

    FlatHeaderRenderer() {
        setFont(Theme.UI_HEADER);
        setForeground(Theme.TEXT_MUTED);
        setBackground(Theme.SURFACE_HIGH);
        setOpaque(true);
        setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value,
                                                    boolean isSelected, boolean hasFocus,
                                                    int row, int column) {
        setText(value == null ? "" : value.toString());
        return this;
    }
}
