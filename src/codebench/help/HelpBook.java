package codebench.help;

import codebench.AppHome;
import codebench.storage.AppLog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Documentación de la ayuda: páginas HTML de la carpeta {@code ayuda}, junto a la aplicación.
 * Se leen en local al abrir la ayuda; no hay conexión a Internet.
 */
public final class HelpBook {

    /** Carpeta de la ayuda, relativa a la carpeta de la aplicación (igual que workspace y lib). */
    public static final String FOLDER = "ayuda";

    /** Orden de los temas en la lista. Los archivos que no estén aquí van al final, por nombre. */
    private static final List<String> ORDER = Arrays.asList(
            "inicio.html", "atajos.html", "leet.html", "onlicode.html", "versiones-java.html", "java-8.html",
            "java-9-10.html", "java-11.html", "java-14-17.html", "java-21.html");

    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern HEAD = Pattern.compile("<head>.*?</head>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** Una página de la ayuda: nombre de archivo, título, HTML y texto plano para buscar. */
    public static final class Topic {
        private final String file;
        private final String title;
        private final String html;
        private final String text;

        Topic(String file, String title, String html, String text) {
            this.file = file;
            this.title = title;
            this.html = html;
            this.text = text;
        }

        public String getFile() {
            return file;
        }

        public String getTitle() {
            return title;
        }

        public String getHtml() {
            return html;
        }

        /** Texto de la página sin etiquetas, con espacios simples. */
        public String getText() {
            return text;
        }
    }

    private final List<Topic> topics;
    private final boolean missing;

    private HelpBook(List<Topic> topics, boolean missing) {
        this.topics = topics;
        this.missing = missing;
    }

    /** Carga la ayuda de la carpeta de la aplicación. */
    public static HelpBook loadDefault() {
        return load(AppHome.ayuda());
    }

    /**
     * Lee todas las páginas HTML de la carpeta. Si la carpeta no existe o no se puede leer,
     * devuelve una ayuda vacía marcada como no encontrada (la ventana lo explica al usuario).
     */
    public static HelpBook load(Path folder) {
        if (!Files.isDirectory(folder)) {
            return new HelpBook(Collections.<Topic>emptyList(), true);
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*.html")) {
            for (Path file : stream) {
                files.add(file);
            }
        } catch (IOException e) {
            AppLog.error("No se pudo leer la carpeta de ayuda", e);
            return new HelpBook(Collections.<Topic>emptyList(), true);
        }
        files.sort(Comparator.comparingInt((Path p) -> rank(p.getFileName().toString()))
                .thenComparing(p -> p.getFileName().toString()));

        List<Topic> list = new ArrayList<>();
        for (Path file : files) {
            try {
                String html = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                list.add(new Topic(file.getFileName().toString(), titleOf(html), html, plainText(html)));
            } catch (IOException e) {
                AppLog.error("No se pudo leer la página de ayuda " + file.getFileName(), e);
            }
        }
        return new HelpBook(Collections.unmodifiableList(list), false);
    }

    private static int rank(String file) {
        int index = ORDER.indexOf(file);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    public List<Topic> getTopics() {
        return topics;
    }

    /** True si la carpeta de la ayuda no existe o no se pudo leer. */
    public boolean isMissing() {
        return missing;
    }

    /** Página con ese nombre de archivo, o null si no existe. */
    public Topic byFile(String file) {
        for (Topic topic : topics) {
            if (topic.getFile().equals(file)) {
                return topic;
            }
        }
        return null;
    }

    static String titleOf(String html) {
        Matcher m = TITLE.matcher(html);
        return m.find() ? decode(m.group(1)).trim() : "";
    }

    /** Texto plano de la página: sin cabecera, sin etiquetas, con entidades decodificadas. */
    static String plainText(String html) {
        String body = HEAD.matcher(html).replaceAll(" ");
        body = TAG.matcher(body).replaceAll(" ");
        return SPACES.matcher(decode(body)).replaceAll(" ").trim();
    }

    static String decode(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&");
    }
}
