package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.BasicMenuItemUI;
import java.awt.EventQueue;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;

/**
 * Menú «+» de la franja de pestañas: una entrada por plantilla. Tiene el aspecto del menú «⋯» y su mismo manejo de
 * teclado: con Enter, la primera entrada queda resaltada y un segundo Enter la activa.
 */
final class NewNoteMenu {

    private final JPopupMenu popup = new JPopupMenu();
    private long closedAt;

    NewNoteMenu(Consumer<NoteTemplate> onChoose) {
        popup.setBackground(Theme.SURFACE_HIGH);
        popup.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        for (NoteTemplate template : NoteTemplate.values()) {
            JMenuItem item = new Item(template.label());
            item.addActionListener(e -> onChoose.accept(template));
            popup.add(item);
        }
        popup.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                closedAt = System.currentTimeMillis();
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
    }

    boolean isOpen() {
        return popup.isVisible();
    }

    /**
     * Pulsar «+» con el menú abierto lo cierra al pulsar fuera; el botón recibe después la acción al soltar.
     * Esa acción no debe volver a abrirlo.
     */
    boolean closedByThisClick() {
        return EventQueue.getCurrentEvent() instanceof MouseEvent && System.currentTimeMillis() - closedAt < 400;
    }

    /** Muestra el menú bajo el botón «+». Con teclado, la primera plantilla queda resaltada. */
    void open(JComponent anchor, boolean keyboard) {
        popup.show(anchor, 0, anchor.getHeight());
        if (keyboard) {
            highlightFirst();
        }
    }

    void close() {
        MenuSelectionManager.defaultManager().clearSelectedPath();
        popup.setVisible(false);
    }

    /** Enter con el menú abierto: activa la plantilla resaltada o, si no hay ninguna, resalta la primera. */
    void activateHighlighted() {
        MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
        MenuElement last = path.length > 0 ? path[path.length - 1] : null;
        if (last instanceof JMenuItem) {
            close();
            ((JMenuItem) last).doClick();
        } else {
            highlightFirst();
        }
    }

    private void highlightFirst() {
        if (popup.getComponentCount() > 0 && popup.getComponent(0) instanceof JMenuItem) {
            MenuSelectionManager.defaultManager().setSelectedPath(
                    new MenuElement[] {popup, (JMenuItem) popup.getComponent(0)});
        }
    }

    /*
     * Elemento con su propia UI: la selección usa los colores del menú y no los de Metal, que no salen de Theme.
     */

    private static final class Item extends JMenuItem {

        Item(String text) {
            super(text);
            setFont(Theme.UI_SMALL);
            setForeground(Theme.TEXT);
            setBackground(Theme.SURFACE_HIGH);
            setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 12));
        }

        @Override
        public void updateUI() {
            setUI(new ItemUI());
        }
    }

    private static final class ItemUI extends BasicMenuItemUI {
        @Override
        protected void installDefaults() {
            super.installDefaults();
            selectionBackground = Theme.SELECTION;
            selectionForeground = Theme.TEXT;
        }
    }
}
