package codebench.notes;

import codebench.storage.TextFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Archivos de las notas de un proyecto: {proyecto}/notes.md (la principal) y {proyecto}/notes/*.md.
 * Leer y listar no crea carpetas ni archivos; solo {@link #write} y {@link #create} escriben.
 */
public final class NotesStore {

    public static final String FOLDER_NAME = "notes";
    private static final String ROOT_NAME = "notes.md";
    private static final String EXTENSION = ".md";
    public static final Comparator<Path> BY_NAME = Comparator
            .comparing((Path path) -> path.getFileName().toString().toLowerCase(Locale.ROOT))
            .thenComparing(path -> path.getFileName().toString());
    /** Nombres que se prueban al crear una nota: base, base-2, base-3… */
    private static final int MAX_NAMES = 1000;

    private final Path projectPath;

    public NotesStore(Path projectPath) {
        this.projectPath = projectPath;
    }

    /** {proyecto}/notes.md. Puede no existir: entonces la nota principal está vacía. */
    public Path rootFile() {
        return projectPath.resolve(ROOT_NAME);
    }

    /** Los {@code .md} de notes/, ordenados por nombre sin distinguir mayúsculas. Vacía si la carpeta no existe. */
    public List<Path> extraFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        Path folder = projectPath.resolve(FOLDER_NAME);
        if (!Files.isDirectory(folder)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder,
                entry -> entry.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION))) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry)) {
                    files.add(entry);
                }
            }
        }
        files.sort(BY_NAME);
        return files;
    }

    /**
     * Si el archivo es una nota del proyecto: {@code notes.md} de la raíz, o un {@code .md} directo de notes/. Los de
     * subcarpetas de notes/ y los de otras carpetas no lo son. Solo cuenta si existe y es un archivo.
     */
    public boolean isNote(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        if (!Files.isRegularFile(abs)) {
            return false;
        }
        if (abs.equals(rootFile().toAbsolutePath().normalize())) {
            return true;
        }
        Path folder = projectPath.resolve(FOLDER_NAME).toAbsolutePath().normalize();
        return folder.equals(abs.getParent())
                && abs.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION);
    }

    /** Nombre relativo al proyecto, para avisos y sugerencias: {@code notes.md} o {@code notes/nombre.md}. */
    public String displayName(Path file) {
        return projectPath.relativize(file).toString().replace('\\', '/');
    }

    /** Lee una nota. Falla si el archivo no es texto UTF-8, para no mostrarlo dañado ni guardarlo así. */
    /** Cuándo se escribió el archivo por última vez. */
    public Instant lastModified(Path file) throws IOException {
        return Files.getLastModifiedTime(file).toInstant();
    }

    public String read(Path file) throws IOException {
        return TextFiles.readText(file);
    }

    /** Escribe una nota en UTF-8, creando el archivo si no existe. */
    public void write(Path file, String text) throws IOException {
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Crea notes/{baseName}.md con el texto y crea la carpeta notes/ si no existe. Nunca sobrescribe: si el nombre
     * ya existe, prueba baseName-2, baseName-3… Devuelve el archivo creado.
     */
    public Path create(String baseName, String text) throws IOException {
        Path folder = projectPath.resolve(FOLDER_NAME);
        Files.createDirectories(folder);
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int n = 1; n <= MAX_NAMES; n++) {
            Path file = folder.resolve((n == 1 ? baseName : baseName + "-" + n) + EXTENSION);
            try {
                // CREATE_NEW falla si ya existe: así nunca se pisa una nota.
                Files.write(file, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return file;
            } catch (FileAlreadyExistsException e) {
                // Nombre ocupado: se prueba el siguiente.
            }
        }
        throw new IOException("No hay nombre libre para " + baseName + " en " + folder);
    }
}
