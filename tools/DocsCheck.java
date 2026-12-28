package codebench.ui;

import codebench.help.HelpBook;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La documentación y los textos acompañan a la interfaz, sin ventana. Se ejecuta desde la raíz del repositorio:
 * <ul>
 *   <li>{@code Messages} y {@code Messages_en} tienen las mismas claves, ningún texto vacío y los mismos marcadores
 *       {n} en cada clave.</li>
 *   <li>La ayuda (F1) trae los temas de Leet y de OnliCode, en su orden, y sus páginas nombran los atajos y las
 *       funciones nuevas.</li>
 *   <li>La guía de uso y el sistema de diseño describen el estado actual y no el anterior.</li>
 *   <li>El README lista cada comprobación de {@code tools/} que se ejecuta sin ventana.</li>
 * </ul>
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.DocsCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class DocsCheck {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)");
    /** Abre ventanas (y su prueba de Copiar solución usa el portapapeles): el README la nombra aparte. */
    private static final String WINDOWED = "LeetNavigationCheck";

    public static void main(String[] args) throws Exception {
        messages();
        help();
        guide();
        readme();
        System.out.println("OK DocsCheck");
    }

    private static void messages() {
        ResourceBundle es = ResourceBundle.getBundle("codebench.i18n.Messages", Locale.ROOT);
        ResourceBundle en = ResourceBundle.getBundle("codebench.i18n.Messages", Locale.ENGLISH);
        Set<String> spanish = new TreeSet<>(es.keySet());
        Set<String> english = new TreeSet<>(en.keySet());
        Set<String> onlySpanish = new TreeSet<>(spanish);
        onlySpanish.removeAll(english);
        Set<String> onlyEnglish = new TreeSet<>(english);
        onlyEnglish.removeAll(spanish);
        expect(onlySpanish.isEmpty(), "claves solo en español: " + onlySpanish);
        expect(onlyEnglish.isEmpty(), "claves solo en inglés: " + onlyEnglish);
        for (String key : spanish) {
            String spanishText = es.getString(key);
            String englishText = en.getString(key);
            expect(!spanishText.trim().isEmpty() || key.endsWith(".empty") || key.startsWith("empty."),
                    "texto vacío en español: " + key);
            expect(!englishText.trim().isEmpty() || spanishText.trim().isEmpty(), "texto vacío en inglés: " + key);
            expect(placeholders(spanishText).equals(placeholders(englishText)),
                    "marcadores distintos en «" + key + "»: " + placeholders(spanishText) + " y "
                            + placeholders(englishText));
        }
    }

    private static Set<String> placeholders(String text) {
        Set<String> found = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static void help() {
        HelpBook book = HelpBook.load(Paths.get("ayuda"));
        expect(!book.isMissing(), "no se encontró la carpeta ayuda");
        List<String> files = new ArrayList<>();
        for (HelpBook.Topic topic : book.getTopics()) {
            files.add(topic.getFile());
        }
        List<String> start = files.subList(0, Math.min(4, files.size()));
        expect(start.equals(java.util.Arrays.asList("inicio.html", "atajos.html", "leet.html", "onlicode.html")),
                "los cuatro primeros temas de la ayuda son inicio, atajos, Leet y OnliCode: " + start);

        String shortcuts = book.byFile("atajos.html").getText();
        String onlicode = book.byFile("onlicode.html").getText();
        String leet = book.byFile("leet.html").getText();
        String home = book.byFile("inicio.html").getText();
        for (String key : new String[] {"Ctrl+B", "Ctrl+J", "Ctrl+Shift+N"}) {
            expect(shortcuts.contains(key), "atajos.html no lista " + key);
            expect(onlicode.contains(key), "onlicode.html no lista " + key);
        }
        for (String term : new String[] {"Explorador", "Consola", "Notas", "__pycache__", "Mostrar archivos generados",
                "Barra de formato", "cada proyecto", "dos filas", "Guardado"}) {
            expect(onlicode.toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT)),
                    "onlicode.html no explica «" + term + "»");
        }
        for (String term : new String[] {"franja de resultados", "una sola vez", "Listo", "Vista previa", "Firma",
                "Ln"}) {
            expect(leet.contains(term), "leet.html no explica «" + term + "»");
        }
        expect(home.contains("OnliCode") && home.contains("Leet"), "inicio.html no lista los temas de Leet y OnliCode");
    }

    private static void guide() throws IOException {
        String usage = read("docs/USO.md");
        for (String term : new String[] {"Ctrl+B", "Ctrl+J", "Ctrl+Shift+N", "Mostrar archivos generados",
                "Barra de formato", "franja de resultados", "una sola vez", "__pycache__", "solo con el **Explorador**"}) {
            expect(usage.contains(term), "docs/USO.md no explica «" + term + "»");
        }
        expect(!usage.contains("**Notas** se muestra por defecto"), "docs/USO.md dice que Notas abre visible");
        expect(!usage.contains("La barra de formato aparece"), "docs/USO.md dice que la barra de formato siempre aparece");

        String design = read("docs/sistema-de-diseno.md");
        for (String term : new String[] {"PanelDock", "PanelShortcuts", "SaveIndicator", "GeneratedFiles", "RunOutcome",
                "EditorFooter", "one row"}) {
            expect(design.contains(term), "docs/sistema-de-diseno.md no recoge «" + term + "»");
        }
    }

    private static void readme() throws IOException {
        String readme = read("README.md");
        List<String> checks = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(Paths.get("tools"), "*Check.java")) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                checks.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        Collections.sort(checks);
        expect(checks.size() >= 14, "se esperaban al menos 14 comprobaciones en tools/, hay " + checks.size());
        for (String check : checks) {
            expect(readme.contains(check), "README.md no menciona " + check);
        }
        expect(readme.contains("test-needs-build.ps1"), "README.md no menciona test-needs-build.ps1");
        expect(readme.contains(WINDOWED) && readme.contains("abre ventanas"),
                "README.md debe avisar de que " + WINDOWED + " abre ventanas");
    }

    private static String read(String file) throws IOException {
        return new String(Files.readAllBytes(Paths.get(file)), StandardCharsets.UTF_8);
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
