package codebench.ui;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.awt.FontFormatException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Shared charcoal palette and local typography for Swing. */
public final class Theme {

    /**
     * Familias instaladas. Enumerarlas cuesta cientos de milisegundos: la lista se construye solo la primera vez que
     * alguien pregunta por una letra concreta (las preferencias de Notas), no al arrancar.
     */
    private static final class InstalledFonts {
        static final Set<String> NAMES = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
    }

    /** Devuelve {@code preferred} si el sistema la tiene; si no, {@code fallback}. No enumera las familias. */
    private static String pickFont(String preferred, String fallback) {
        // Una familia que no existe se resuelve como «Dialog».
        return new Font(preferred, Font.PLAIN, 13).getFamily(Locale.ENGLISH).equalsIgnoreCase(preferred)
                ? preferred : fallback;
    }

    /** Si la letra está instalada en este equipo. Las preferencias de letra lo usan en lugar de repetir la búsqueda. */
    public static boolean isInstalled(String family) {
        return InstalledFonts.NAMES.contains(family);
    }

    private static Font loadFace(String name, int style) {
        String resource = "/fonts/CodeBenchSans-" + name + ".ttf";
        try {
            // Con un archivo la fuente se lee en 1 ms; con un flujo, Java la copia antes a un archivo temporal (~470 ms).
            File file = fontFile(resource);
            if (file != null) {
                return register(Font.createFont(Font.TRUETYPE_FONT, file), style);
            }
        } catch (IOException | FontFormatException | RuntimeException ignored) {
            // Se prueba con el flujo y, si tampoco, con las fuentes del sistema.
        }
        try (InputStream input = Theme.class.getResourceAsStream(resource)) {
            if (input != null) {
                return register(Font.createFont(Font.TRUETYPE_FONT, input), style);
            }
        } catch (IOException | FontFormatException ignored) {
            // Allow startup with system fonts when an asset is unavailable.
        }
        return new Font(pickFont("Inter", pickFont("Segoe UI", Font.SANS_SERIF)), style, 13);
    }

    private static Font register(Font face, int style) {
        GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(face);
        return face.deriveFont(style, 13f);
    }

    /**
     * El recurso como archivo en disco, o null si no se puede. En desarrollo ya lo es; en el ejecutable portable va
     * dentro de codebench.jar y se extrae una vez a la carpeta temporal para reutilizarlo en los arranques siguientes.
     */
    private static File fontFile(String resource) throws IOException {
        URL url = Theme.class.getResource(resource);
        if (url == null) {
            return null;
        }
        if ("file".equals(url.getProtocol())) {
            try {
                return new File(url.toURI());
            } catch (URISyntaxException e) {
                return null;
            }
        }
        byte[] bytes;
        try (InputStream input = url.openStream()) {
            bytes = input.readAllBytes();
        }
        String user = String.valueOf(System.getProperty("user.name")).replaceAll("[^A-Za-z0-9_.-]", "_");
        Path folder = Paths.get(System.getProperty("java.io.tmpdir"), "codebench-fonts-" + user);
        Files.createDirectories(folder);
        Path target = folder.resolve(resource.substring(resource.lastIndexOf('/') + 1));
        if (!Files.isRegularFile(target) || !Arrays.equals(Files.readAllBytes(target), bytes)) {
            Path partial = Files.createTempFile(folder, "font", ".part");
            Files.write(partial, bytes);
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target.toFile();
    }
    private static final String MONO_FAMILY = pickFont("JetBrains Mono", "Consolas");

    // Surface hierarchy.
    public static final Color BACKGROUND = new Color(0x191A1C);
    public static final Color SURFACE = new Color(0x202225);
    public static final Color SURFACE_HIGH = new Color(0x282B2F);
    public static final Color OUTLINE = new Color(0x363A3F);
    public static final Color CONTROL_BORDER = new Color(0x828C97);
    // Text hierarchy.
    public static final Color TEXT = new Color(0xDADDE1);
    public static final Color TEXT_MUTED = new Color(0xA8B0B9);
    // Slate accent.
    public static final Color ACCENT = new Color(0x8A9FB6);
    // Primary action fills.
    public static final Color ACCENT_FILL = new Color(0x415973);
    public static final Color ACCENT_HOVER = new Color(0x4A627D);
    public static final Color ACCENT_PRESSED = new Color(0x384E65);
    public static final Color ACCENT_TEXT = new Color(0xA4B7CB);
    public static final Color ON_ACCENT = new Color(0xEEF0F2);
    // Semantic status.
    public static final Color SUCCESS = new Color(0x95B39D);
    public static final Color ERROR = new Color(0xCB9797);
    public static final Color ERROR_TEXT = new Color(0xCB9797);
    public static final Color WARNING = new Color(0xBAA47E);
    // Fondos de los avisos de resultado.
    public static final Color SUCCESS_FILL = new Color(0x25312B);
    public static final Color ERROR_FILL = new Color(0x32282B);
    // Editor selection.
    public static final Color SELECTION = new Color(0x334052);
    // Interactive surface states.
    public static final Color SURFACE_HOVER = new Color(0x303439);
    public static final Color SURFACE_PRESSED = new Color(0x373C42);
    public static final Color GHOST_HOVER = new Color(0x24272B);
    public static final Color DISABLED_FILL = new Color(0x222428);
    public static final Color DISABLED_TEXT = new Color(0x838B94);

    public static final Font UI_FONT = loadFace("Regular", Font.PLAIN);
    public static final Font UI_SMALL = UI_FONT.deriveFont(12f);
    public static final Font UI_HEADER = loadFace("Bold", Font.BOLD);
    public static final Font BRAND_FONT = UI_HEADER.deriveFont(14f);
    public static final Font DIALOG_TITLE = UI_HEADER.deriveFont(16f);
    public static final Font MONO = new Font(MONO_FAMILY, Font.PLAIN, 13);
    public static final Font MONO_VALUE = new Font(MONO_FAMILY, Font.PLAIN, 15);

    private Theme() {
    }

    public static void install() {
        try {
            MetalLookAndFeel.setCurrentTheme(new DarkTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception ignored) {
            return;
        }

        for (String key : new String[]{"Menu.font", "MenuBar.font", "PopupMenu.font", "RadioButtonMenuItem.font",
                "CheckBoxMenuItem.font", "CheckBox.font", "List.font", "Tree.font", "Table.font",
                "TextField.font", "FormattedTextField.font", "Spinner.font", "TabbedPane.font",
                "OptionPane.messageFont", "RadioButton.font", "ToggleButton.font"}) {
            UIManager.put(key, UI_FONT);
        }
        UIManager.put("activeCaption", SURFACE);
        UIManager.put("activeCaptionText", TEXT);
        UIManager.put("activeCaptionBorder", OUTLINE);
        UIManager.put("inactiveCaption", BACKGROUND);
        UIManager.put("inactiveCaptionText", TEXT_MUTED);
        UIManager.put("inactiveCaptionBorder", OUTLINE);
        UIManager.put("Panel.background", BACKGROUND);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("Label.font", UI_FONT);
        UIManager.put("Button.font", UI_FONT);
        UIManager.put("Button.foreground", TEXT);
        UIManager.put("Button.disabledText", DISABLED_TEXT);
        UIManager.put("ToolTip.background", SURFACE_HIGH);
        UIManager.put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.font", UI_SMALL);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(OUTLINE));
        UIManager.put("SplitPane.background", BACKGROUND);
        UIManager.put("ScrollPane.background", SURFACE);
        UIManager.put("Viewport.background", SURFACE);
        UIManager.put("TextArea.background", SURFACE);
        UIManager.put("TextArea.foreground", TEXT);
        UIManager.put("TextArea.font", MONO);
        UIManager.put("TextArea.caretForeground", ACCENT);
        UIManager.put("TextArea.selectionBackground", SELECTION);
        UIManager.put("TextArea.selectionForeground", TEXT);

        UIManager.put("ScrollBarUI", FlatScrollBarUI.class.getName());
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.thumbHighlight", SURFACE_HIGH);
        UIManager.put("ScrollBar.track", BACKGROUND);

        UIManager.put("TableHeaderUI", FlatTableHeaderUI.class.getName());
        UIManager.put("TableHeader.background", SURFACE_HIGH);
        UIManager.put("TableHeader.foreground", TEXT_MUTED);
        UIManager.put("TableHeader.font", UI_HEADER);

        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.selectionBackground", SELECTION);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", OUTLINE);
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());

        UIManager.put("CheckBox.disabledText", DISABLED_TEXT);
        UIManager.put("CheckBox.focus", ACCENT);
        UIManager.put("ComboBoxUI", FlatComboBoxUI.class.getName());
        UIManager.put("ComboBox.background", SURFACE_HIGH);
        UIManager.put("ComboBox.foreground", TEXT);
        UIManager.put("ComboBox.selectionBackground", SELECTION);
        UIManager.put("ComboBox.selectionForeground", TEXT);
        UIManager.put("ComboBox.font", UI_FONT);

        UIManager.put("SplitPaneUI", FlatSplitPaneUI.class.getName());
        UIManager.put("SplitPane.background", BACKGROUND);
        UIManager.put("SplitPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPaneDivider.border", BorderFactory.createEmptyBorder());

        UIManager.put("TextField.background", BACKGROUND);
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.caretForeground", ACCENT);
        UIManager.put("TextField.selectionBackground", SELECTION);
        UIManager.put("TextField.selectionForeground", TEXT);
        UIManager.put("TextField.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(CONTROL_BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        UIManager.put("List.background", SURFACE);
        UIManager.put("List.foreground", TEXT);
        UIManager.put("List.selectionBackground", SELECTION);
        UIManager.put("List.selectionForeground", TEXT);

        UIManager.put("Tree.expandedIcon", new FileIcons.Chevron(true));
        UIManager.put("Tree.collapsedIcon", new FileIcons.Chevron(false));
        UIManager.put("Tree.paintLines", Boolean.FALSE);

        UIManager.put("PopupMenu.background", SURFACE_HIGH);
        UIManager.put("PopupMenu.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(OUTLINE), BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        UIManager.put("MenuItem.background", SURFACE_HIGH);
        UIManager.put("MenuItem.foreground", TEXT);
        UIManager.put("MenuItem.font", UI_FONT);
        UIManager.put("MenuItem.selectionBackground", SELECTION);
        UIManager.put("MenuItem.selectionForeground", TEXT);
        UIManager.put("MenuItem.disabledForeground", DISABLED_TEXT);
        UIManager.put("MenuItem.acceleratorForeground", TEXT_MUTED);
        UIManager.put("MenuItem.borderPainted", Boolean.FALSE);
        UIManager.put("MenuItem.border", BorderFactory.createEmptyBorder(4, 8, 4, 12));

        UIManager.put("OptionPane.background", BACKGROUND);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.buttonFont", UI_FONT);
    }

    private static final class DarkTheme extends DefaultMetalTheme {

        @Override
        public String getName() {
            return "Pro Developer Studio";
        }

        @Override
        protected ColorUIResource getPrimary1() {
            return new ColorUIResource(OUTLINE);
        }

        @Override
        protected ColorUIResource getPrimary2() {
            return new ColorUIResource(SURFACE_HIGH);
        }

        @Override
        protected ColorUIResource getPrimary3() {
            return new ColorUIResource(SURFACE);
        }

        @Override
        protected ColorUIResource getSecondary1() {
            return new ColorUIResource(OUTLINE);
        }

        @Override
        protected ColorUIResource getSecondary2() {
            return new ColorUIResource(SURFACE_HIGH);
        }

        @Override
        protected ColorUIResource getSecondary3() {
            return new ColorUIResource(SURFACE);
        }

        @Override
        protected ColorUIResource getWhite() {
            return new ColorUIResource(SURFACE);
        }

        @Override
        protected ColorUIResource getBlack() {
            return new ColorUIResource(TEXT);
        }

        @Override
        public ColorUIResource getControl() {
            return new ColorUIResource(SURFACE);
        }

        @Override
        public ColorUIResource getControlTextColor() {
            return new ColorUIResource(TEXT);
        }

        @Override
        public ColorUIResource getSystemTextColor() {
            return new ColorUIResource(TEXT);
        }

        @Override
        public ColorUIResource getUserTextColor() {
            return new ColorUIResource(TEXT);
        }

        @Override
        public ColorUIResource getWindowBackground() {
            return new ColorUIResource(BACKGROUND);
        }

        @Override
        public ColorUIResource getFocusColor() {
            return new ColorUIResource(ACCENT);
        }

        @Override
        public ColorUIResource getTextHighlightColor() {
            return new ColorUIResource(SELECTION);
        }

        @Override
        public ColorUIResource getHighlightedTextColor() {
            return new ColorUIResource(TEXT);
        }
    }
}
