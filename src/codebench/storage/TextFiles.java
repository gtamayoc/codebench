package codebench.storage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Lectura de archivos de texto para el editor de código y para las notas. */
public final class TextFiles {

    private TextFiles() {
    }

    /** Lee un archivo de texto UTF-8. Si es binario falla, en vez de mostrarlo dañado y guardarlo así después. */
    public static String readText(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        for (byte b : bytes) {
            if (b == 0) {
                throw new CharacterCodingException();
            }
        }
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }
}
