package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.ScrollPaneConstants;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Franja de pestañas de las notas: una pestaña por documento y, al final, el botón «+». La activa lleva la línea de
 * acento de {@link ToggleChip}. Si no caben, la franja se desplaza en horizontal con su barra, sin cortar las pestañas.
 */
final class NotesTabs extends JScrollPane {

    /** Acciones de la franja. El índice es la posición en la lista pasada a {@link #setTabs}. */
    interface Listener {
        void selected(int index);

        void closeRequested(int index);

        /** El botón «+». */
        void addRequested();
    }

    /** Lo que muestra una pestaña. {@code tooltip} puede ser null. */
    static final class Tab {
        final String title;
        final String tooltip;
        final boolean closable;

        Tab(String title, String tooltip, boolean closable) {
            this.title = title;
            this.tooltip = tooltip;
            this.closable = closable;
        }
    }

    private static final int UNDERLINE_H = 2;
    private static final Color CLEAR = new Color(0x1F, 0x21, 0x23, 0);

    private final Listener listener;
    private final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final List<TabItem> items = new ArrayList<>();
    /** «+»: va al final de la fila, después de las pestañas. */
    private final GlyphButton newNote = new GlyphButton(Texts.get("onlicode.notesNewNote"), false);

    NotesTabs(Listener listener) {
        this.listener = listener;
        newNote.addActionListener(e -> listener.addRequested());
        row.setBackground(Theme.SURFACE);
        setViewportView(row);
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.OUTLINE));
        setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        getViewport().setBackground(Theme.SURFACE);
        // Oculta al inicio: si la barra estuviera visible en la primera medida, la franja saltaría al quitarla.
        getHorizontalScrollBar().setVisible(false);
        // La barra aparece según el ancho: la franja debe crecer para no tapar las pestañas con ella.
        getHorizontalScrollBar().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                revalidate();
            }

            @Override
            public void componentHidden(ComponentEvent e) {
                revalidate();
            }
        });
    }

    /** Sustituye todas las pestañas y marca la de la posición {@code selected}. */
    void setTabs(List<Tab> tabs, int selected) {
        row.removeAll();
        items.clear();
        ButtonGroup group = new ButtonGroup();
        for (int i = 0; i < tabs.size(); i++) {
            int index = i;
            TabItem item = new TabItem(tabs.get(i),
                    () -> listener.selected(index), () -> listener.closeRequested(index));
            group.add(item.title);
            items.add(item);
            row.add(item);
        }
        row.add(newNote);
        validate();
        select(selected);
    }

    /** El botón «+», para anclar el menú de plantillas a él. */
    JComponent addButton() {
        return newNote;
    }

    /** Marca la pestaña de la posición {@code index} y la desplaza a la vista. */
    void select(int index) {
        if (index < 0 || index >= items.size()) {
            return;
        }
        TabItem item = items.get(index);
        item.title.setSelected(true);
        revealComponent(item);
    }

    /** Lleva el foco a la pestaña marcada. */
    void focusSelected() {
        for (TabItem item : items) {
            if (item.title.isSelected()) {
                item.title.requestFocusInWindow();
                return;
            }
        }
    }

    /** Alto de la franja: la fila de pestañas y, solo si aparece, la barra horizontal. */
    private int stripHeight() {
        JScrollBar bar = getHorizontalScrollBar();
        int barHeight = bar.isVisible() ? bar.getPreferredSize().height : 0;
        return row.getPreferredSize().height + barHeight + getInsets().top + getInsets().bottom;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(0, stripHeight());
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(0, stripHeight());
    }

    /** Desplaza la franja hasta que el componente quede a la vista. */
    private static void revealComponent(JComponent component) {
        component.scrollRectToVisible(new Rectangle(0, 0, component.getWidth(), component.getHeight()));
    }

    /** Una pestaña: su título y, si se puede cerrar, su botón ×. Pinta el fondo al pasar el ratón y la línea de la activa. */
    private static final class TabItem extends JPanel {

        final TitleButton title;
        /** Null si la pestaña no se puede cerrar. */
        private final GlyphButton close;
        private final Fade hover = new Fade(this, Fade.QUICK_MS);
        private final Fade selection = new Fade(this, Fade.QUICK_MS);

        TabItem(Tab tab, Runnable onSelect, Runnable onClose) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 0));
            setOpaque(false);
            title = new TitleButton(tab.title);
            title.setToolTipText(tab.tooltip);
            title.addActionListener(e -> onSelect.run());
            title.getModel().addChangeListener(e -> sync());
            title.addFocusListener(revealOnFocus());
            add(title);
            if (tab.closable) {
                close = new GlyphButton(Texts.format("onlicode.notesCloseTab", tab.title), true);
                close.addActionListener(e -> onClose.run());
                close.getModel().addChangeListener(e -> sync());
                close.addFocusListener(revealOnFocus());
                add(close);
            } else {
                close = null;
            }
            sync();
        }

        /** Refleja el ratón encima y la selección. La línea de la selección se anima como en {@link ToggleChip}. */
        private void sync() {
            hover.to(title.getModel().isRollover() || close != null && close.getModel().isRollover());
            selection.to(title.isSelected());
        }

        private FocusAdapter revealOnFocus() {
            return new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    revealComponent(TabItem.this);
                }
            };
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                if (hover.value() > 0f) {
                    g2.setColor(Fade.mix(CLEAR, Theme.SURFACE_HOVER, hover.value()));
                    g2.fillRect(0, 0, getWidth(), getHeight());
                }
                if (selection.value() > 0f) {
                    g2.setColor(Fade.mix(CLEAR, Theme.ACCENT, selection.value()));
                    g2.fillRect(0, getHeight() - UNDERLINE_H, getWidth(), UNDERLINE_H);
                }
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /** Título de la pestaña: texto discreto, iluminado si está activa o bajo el ratón. */
    private static final class TitleButton extends JToggleButton {

        private final FocusRing focusRing;

        TitleButton(String text) {
            super(text, false);
            setFont(Theme.UI_SMALL);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            focusRing = FocusRing.install(this);
            getModel().addChangeListener(e -> syncColor());
            Dialogs.onKey(this, JComponent.WHEN_FOCUSED, "ENTER", this::doClick);
            syncColor();
        }

        private void syncColor() {
            Color color = isSelected() || getModel().isRollover() ? Theme.TEXT : Theme.TEXT_MUTED;
            if (!color.equals(getForeground())) {
                setForeground(color);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                focusRing.paint(g2, 4);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    /**
     * Botón pequeño de la franja: la × de cerrar una pestaña ({@code cross} = true) o el + de nueva nota. Se enfoca con
     * Tab y se activa con Espacio o Enter.
     */
    private static final class GlyphButton extends JButton {

        private static final int GLYPH = 16;
        private final boolean cross;
        private final FocusRing focusRing;
        private final Fade hover = new Fade(this, Fade.QUICK_MS);

        GlyphButton(String tooltip, boolean cross) {
            this.cross = cross;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setPreferredSize(new Dimension(22, 25));
            setToolTipText(tooltip);
            getAccessibleContext().setAccessibleName(tooltip);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            focusRing = FocusRing.install(this);
            getModel().addChangeListener(e -> hover.to(getModel().isRollover()));
            Dialogs.onKey(this, JComponent.WHEN_FOCUSED, "ENTER", this::doClick);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int x = (getWidth() - GLYPH) / 2;
                int y = (getHeight() - GLYPH) / 2;
                if (hover.value() > 0f) {
                    g2.setColor(Fade.mix(CLEAR, Theme.SURFACE_HOVER, hover.value()));
                    g2.fill(new RoundRectangle2D.Float(x, y, GLYPH, GLYPH, 6, 6));
                }
                g2.setColor(getModel().isRollover() ? Theme.TEXT : Theme.TEXT_MUTED);
                g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int left = x + 5;
                int right = x + GLYPH - 5;
                int top = y + 5;
                int bottom = y + GLYPH - 5;
                if (cross) {
                    g2.drawLine(left, top, right, bottom);
                    g2.drawLine(right, top, left, bottom);
                } else {
                    int middleX = x + GLYPH / 2;
                    int middleY = y + GLYPH / 2;
                    g2.drawLine(left, middleY, right, middleY);
                    g2.drawLine(middleX, top, middleX, bottom);
                }
                focusRing.paint(g2, 4);
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
