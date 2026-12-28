package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.plaf.basic.BasicMenuItemUI;

/** Menú de acciones de Leet con navegación nativa por teclado. */
final class ActionMenu {
    final ActionButton button;
    private final JPopupMenu popup = new JPopupMenu();

    ActionMenu(String title) {
        button = new ActionButton(title, ActionButton.Style.GHOST);
        popup.setBackground(Theme.SURFACE_HIGH);
        popup.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        button.addActionListener(e -> {
            popup.show(button, button.getWidth() - popup.getPreferredSize().width, button.getHeight());
            MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[]{popup});
        });
        Dialogs.onKey(button, javax.swing.JComponent.WHEN_FOCUSED, "ENTER", button::doClick);
        button.getAccessibleContext().setAccessibleDescription(title);
    }

    JMenuItem addAction(String title, String shortcut, Runnable action) {
        JMenuItem item = new JMenuItem(title);
        item.setUI(new BasicMenuItemUI() {
            @Override
            protected void installDefaults() {
                super.installDefaults();
                selectionBackground = Theme.SELECTION;
                selectionForeground = Theme.TEXT;
            }
        });
        item.setFont(Theme.UI_FONT);
        item.setBackground(Theme.SURFACE_HIGH);
        item.setForeground(Theme.TEXT);
        item.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        if (shortcut != null) item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
        item.addActionListener(e -> action.run());
        popup.add(item);
        return item;
    }

    void addSeparator() {
        popup.addSeparator();
    }
}
