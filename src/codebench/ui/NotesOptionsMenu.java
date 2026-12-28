package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.BasicCheckBoxMenuItemUI;
import javax.swing.plaf.basic.BasicMenuUI;
import javax.swing.plaf.basic.BasicRadioButtonMenuItemUI;
import java.awt.EventQueue;
import java.awt.Font;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Menú «⋯» de Notas: fondo claro y letras de la Edición y de la Vista. Sus colores son los suyos, incluida la
 * selección: {@code Theme.install()} no cambia, para no alterar otros menús de la aplicación.
 */
final class NotesOptionsMenu {

    /** Letras que se ofrecen, en este orden. Las que no estén instaladas se omiten. */
    static final String[] FONTS = {"Inter", "Segoe UI", "Georgia", "JetBrains Mono", "Consolas"};

    /** Acciones del menú sobre las preferencias de notas. */
    interface Listener {
        void lightChanged(boolean light);

        void formatBarChanged(boolean visible);

        void editorFontChosen(String family);

        void viewFontChosen(String family);
    }

    private final OptionsButton button;
    private final JPopupMenu popup = new JPopupMenu();
    private final JCheckBoxMenuItem light;
    private final JCheckBoxMenuItem formatBar;
    private final JMenu editorFonts;
    private final JMenu viewFonts;
    private long closedAt;

    NotesOptionsMenu(OptionsButton button, Listener listener) {
        this.button = button;
        light = new CheckItem(Texts.get("onlicode.notesLight"));
        style(light, Theme.UI_SMALL);
        light.addActionListener(e -> listener.lightChanged(light.isSelected()));
        formatBar = new CheckItem(Texts.get("onlicode.notesFormatBar"));
        style(formatBar, Theme.UI_SMALL);
        formatBar.addActionListener(e -> listener.formatBarChanged(formatBar.isSelected()));
        editorFonts = fontMenu(Texts.get("onlicode.notesEditorFont"), listener::editorFontChosen);
        viewFonts = fontMenu(Texts.get("onlicode.notesViewFont"), listener::viewFontChosen);

        popup.setBackground(Theme.SURFACE_HIGH);
        popup.setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        popup.add(light);
        popup.add(formatBar);
        popup.addSeparator();
        popup.add(editorFonts);
        popup.add(viewFonts);
        popup.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                button.setOpen(true);
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                closedAt = System.currentTimeMillis();
                button.setOpen(false);
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
                button.setOpen(false);
            }
        });
    }

    /** Marca el fondo y las letras activas. Se llama antes de abrir, para reflejar el estado actual. */
    void refresh(boolean lightOn, boolean formatBarOn, String editorFamily, String viewFamily) {
        light.setSelected(lightOn);
        formatBar.setSelected(formatBarOn);
        select(editorFonts, editorFamily);
        select(viewFonts, viewFamily);
    }

    boolean isOpen() {
        return popup.isVisible();
    }

    /**
     * Pulsar ⋯ con el menú abierto lo cierra al pulsar fuera; el botón recibe después la acción al soltar.
     * Esa acción no debe volver a abrirlo.
     */
    boolean closedByThisClick() {
        return EventQueue.getCurrentEvent() instanceof MouseEvent && System.currentTimeMillis() - closedAt < 400;
    }

    /** Muestra el menú alineado a la derecha del botón. Con teclado, el primer elemento queda resaltado. */
    void open(boolean keyboard) {
        popup.show(button, button.getWidth() - popup.getPreferredSize().width, button.getHeight());
        if (keyboard) {
            highlight(light);
        }
    }

    void close() {
        MenuSelectionManager.defaultManager().clearSelectedPath();
        popup.setVisible(false);
    }

    /** Enter con el menú abierto: abre el submenú resaltado o activa el elemento resaltado. */
    void activateHighlighted() {
        MenuSelectionManager manager = MenuSelectionManager.defaultManager();
        MenuElement[] path = manager.getSelectedPath();
        MenuElement last = path.length > 0 ? path[path.length - 1] : null;
        if (last instanceof JMenu) {
            openSubmenu((JMenu) last);
        } else if (last instanceof JPopupMenu && path.length > 1 && path[path.length - 2] instanceof JMenu) {
            // El submenú ya está abierto (Swing lo abre al resaltarlo): Enter entra en él.
            highlightFirstIn((JMenu) path[path.length - 2]);
        } else if (last instanceof JMenuItem) {
            close();
            ((JMenuItem) last).doClick();
        } else {
            highlight(light);
        }
    }

    /** Abre el submenú. Si se abre con teclado, fontMenu resalta su letra activa. */
    private void openSubmenu(JMenu submenu) {
        MenuSelectionManager manager = MenuSelectionManager.defaultManager();
        manager.setSelectedPath(append(manager.getSelectedPath(), submenu.getPopupMenu()));
    }

    /** Resalta la letra activa del submenú, o la primera, si su popup es el último elemento de la ruta. */
    private static void highlightFirstIn(JMenu submenu) {
        MenuSelectionManager manager = MenuSelectionManager.defaultManager();
        MenuElement[] path = manager.getSelectedPath();
        JMenuItem first = firstChoice(submenu);
        if (first != null && path.length > 0 && path[path.length - 1] == submenu.getPopupMenu()) {
            manager.setSelectedPath(append(path, first));
        }
    }

    private static MenuElement[] append(MenuElement[] path, MenuElement element) {
        MenuElement[] out = Arrays.copyOf(path, path.length + 1);
        out[path.length] = element;
        return out;
    }

    private void highlight(JMenuItem item) {
        MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[] {popup, item});
    }

    /** Submenú de letras: solo las instaladas, cada una con su propia letra y una sola activa. */
    private static JMenu fontMenu(String title, Consumer<String> onChoose) {
        JMenu menu = new SubMenu(title);
        style(menu, Theme.UI_SMALL);
        menu.getPopupMenu().setBackground(Theme.SURFACE_HIGH);
        menu.getPopupMenu().setBorder(BorderFactory.createLineBorder(Theme.OUTLINE));
        ButtonGroup group = new ButtonGroup();
        for (String family : FONTS) {
            if (!Theme.isInstalled(family)) {
                continue;
            }
            JRadioButtonMenuItem item = new RadioItem(family);
            style(item, new Font(family, Font.PLAIN, 13));
            item.addActionListener(e -> onChoose.accept(family));
            group.add(item);
            menu.add(item);
        }
        menu.setEnabled(menu.getItemCount() > 0);
        // Con teclado, al abrirse el submenú queda resaltada su letra activa (o la primera) para que Enter la aplique.
        menu.getPopupMenu().addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                if (EventQueue.getCurrentEvent() instanceof KeyEvent) {
                    SwingUtilities.invokeLater(() -> highlightFirstIn(menu));
                }
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
        return menu;
    }

    private static void select(JMenu menu, String family) {
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item != null) {
                item.setSelected(item.getText().equals(family));
            }
        }
    }

    /** El elemento marcado del submenú o, si no hay ninguno, el primero. */
    private static JMenuItem firstChoice(JMenu menu) {
        JMenuItem first = null;
        for (int i = 0; i < menu.getItemCount(); i++) {
            JMenuItem item = menu.getItem(i);
            if (item == null) {
                continue;
            }
            if (item.isSelected()) {
                return item;
            }
            if (first == null) {
                first = item;
            }
        }
        return first;
    }

    private static void style(JMenuItem item, Font font) {
        item.setFont(font);
        item.setForeground(Theme.TEXT);
        item.setBackground(Theme.SURFACE_HIGH);
        item.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 12));
    }

    /*
     * Elementos con su propia UI: la selección usa los colores del menú y no los de Metal, que no salen de
     * Theme. Cada clase fija su UI al crearse (updateUI), así que no hace falta tocar los UIManager.
     */

    private static final class CheckItem extends JCheckBoxMenuItem {

        CheckItem(String text) {
            super(text);
        }

        @Override
        public void updateUI() {
            setUI(new CheckUI());
        }
    }

    private static final class RadioItem extends JRadioButtonMenuItem {

        RadioItem(String text) {
            super(text);
        }

        @Override
        public void updateUI() {
            setUI(new RadioUI());
        }
    }

    private static final class SubMenu extends JMenu {

        SubMenu(String text) {
            super(text);
        }

        @Override
        public void updateUI() {
            setUI(new SubMenuUI());
        }
    }

    private static final class CheckUI extends BasicCheckBoxMenuItemUI {
        @Override
        protected void installDefaults() {
            super.installDefaults();
            selectionBackground = Theme.SELECTION;
            selectionForeground = Theme.TEXT;
        }
    }

    private static final class RadioUI extends BasicRadioButtonMenuItemUI {
        @Override
        protected void installDefaults() {
            super.installDefaults();
            selectionBackground = Theme.SELECTION;
            selectionForeground = Theme.TEXT;
        }
    }

    private static final class SubMenuUI extends BasicMenuUI {
        @Override
        protected void installDefaults() {
            super.installDefaults();
            selectionBackground = Theme.SELECTION;
            selectionForeground = Theme.TEXT;
        }
    }
}
