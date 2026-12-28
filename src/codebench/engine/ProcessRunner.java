package codebench.engine;

import codebench.i18n.Texts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Ejecuta un comando en un proceso aparte, con límite de tiempo y salida acotada. */
final class ProcessRunner {

    static final int MAX_OUTPUT_CHARS = 64 * 1024;
    static final long READ_GRACE_MS = 2_000L;
    /**
     * La salida se lee como UTF-8, pero Java escribe en la codificación de Windows cuando no hay consola
     * y los acentos se perdían. La primera pareja vale hasta Java 18 y la segunda desde Java 19.
     */
    static final List<String> UTF8_OUTPUT = List.of(
            "-Dsun.stdout.encoding=UTF-8", "-Dsun.stderr.encoding=UTF-8",
            "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8");

    /** Resultado de un proceso. exitCode es -1 si se cortó por tiempo. */
    static final class Output {
        final int exitCode;
        final String stdout;
        final String stderr;
        final boolean timedOut;
        final long nanos;

        Output(int exitCode, String stdout, String stderr, boolean timedOut, long nanos) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
            this.timedOut = timedOut;
            this.nanos = nanos;
        }
    }

    private ProcessRunner() {
    }

    static Output run(List<String> command, Path dir, long timeoutMs) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(dir.toFile());
        long start = System.nanoTime();
        Process process = builder.start();
        process.getOutputStream().close();
        CompletableFuture<String> stdout =
                CompletableFuture.supplyAsync(() -> readLimited(process.getInputStream()));
        CompletableFuture<String> stderr =
                CompletableFuture.supplyAsync(() -> readLimited(process.getErrorStream()));
        boolean finished;
        try {
            finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(READ_GRACE_MS, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            try {
                // Se espera al cierre para que Windows suelte los archivos y la carpeta temporal se pueda borrar.
                process.waitFor(READ_GRACE_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
                // Ya se estaba deteniendo.
            }
            Thread.currentThread().interrupt();
            return new Output(-1, "", Texts.get("engine.interrupted"), false, System.nanoTime() - start);
        }
        long nanos = System.nanoTime() - start;
        String out = awaitOrEmpty(stdout);
        String err = awaitOrEmpty(stderr);
        return new Output(finished ? process.exitValue() : -1, out, err, !finished, nanos);
    }

    static String readLimited(InputStream in) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        boolean truncated = false;
        byte[] chunk = new byte[4096];
        try {
            int n;
            while ((n = in.read(chunk)) != -1) {
                if (buffer.size() < MAX_OUTPUT_CHARS) {
                    buffer.write(chunk, 0, Math.min(n, MAX_OUTPUT_CHARS - buffer.size()));
                } else {
                    truncated = true;
                }
            }
        } catch (IOException ignored) {
            // El proceso terminó o fue cerrado: se devuelve lo leído.
        }
        String text = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        return truncated ? text + "\n" + codebench.i18n.Texts.get("engine.outputTruncated") : text;
    }

    static String awaitOrEmpty(CompletableFuture<String> future) {
        try {
            return future.get(READ_GRACE_MS, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return "";
        }
    }

    static void deleteRecursively(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            List<Path> ordered = new ArrayList<>();
            paths.forEach(ordered::add);
            ordered.sort(Comparator.reverseOrder());
            for (Path p : ordered) {
                Files.deleteIfExists(p);
            }
        } catch (IOException ignored) {
            // Si Windows mantiene un archivo abierto, la carpeta queda en runs/ y se limpia después.
        }
    }
}
