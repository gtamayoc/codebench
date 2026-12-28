package codebench.engine;

import codebench.i18n.Texts;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Compila y ejecuta un archivo de OnliCode (Java o Python) y entrega la salida según se produce.
 * Cada objeto sirve para una ejecución. {@link #run} bloquea: debe llamarse fuera del hilo de eventos.
 * {@link #stop} se puede llamar desde cualquier hilo y vale tanto al compilar como al ejecutar.
 */
public final class OnliCodeRunner {

    public enum Phase { COMPILING, RUNNING }

    public enum Status { OK, COMPILE_ERROR, RUNTIME_ERROR, TIMEOUT, STOPPED, NO_RUNTIME, INTERNAL_ERROR }

    /** Recibe el avance. Se llama desde hilos de trabajo, no desde el hilo de eventos. */
    public interface Listener {
        void phase(Phase phase);

        void output(boolean error, String text);
    }

    public static final class Outcome {
        private final Status status;
        private final int exitCode;
        private final long millis;
        private final String message;

        private Outcome(Status status, int exitCode, long millis, String message) {
            this.status = status;
            this.exitCode = exitCode;
            this.millis = millis;
            this.message = message;
        }

        public Status getStatus() {
            return status;
        }

        public int getExitCode() {
            return exitCode;
        }

        /** Tiempo de ejecución del programa, sin contar la compilación. */
        public long getMillis() {
            return millis;
        }

        /** Salida del compilador o descripción del error interno. Vacío en los demás casos. */
        public String getMessage() {
            return message;
        }
    }

    public static final long RUN_TIMEOUT_MS = 30_000L;
    private static final long COMPILE_TIMEOUT_MS = 60_000L;

    private final long runTimeoutMs;
    private Process process;
    private boolean stopped;

    public OnliCodeRunner() {
        this(RUN_TIMEOUT_MS);
    }

    OnliCodeRunner(long runTimeoutMs) {
        this.runTimeoutMs = runTimeoutMs;
    }

    /** No lanza excepciones: los fallos se devuelven en el resultado. */
    public Outcome run(OnliCodeLang lang, Path file, Listener listener) {
        Path absolute = file.toAbsolutePath();
        try {
            List<String> command;
            if (lang == OnliCodeLang.JAVA) {
                String javac = findJavac();
                String java = findJava();
                if (javac == null || java == null) {
                    return result(Status.NO_RUNTIME);
                }
                listener.phase(Phase.COMPILING);
                String errors = compile(javac, absolute);
                if (isStopped()) {
                    return result(Status.STOPPED);
                }
                if (errors != null) {
                    return new Outcome(Status.COMPILE_ERROR, -1, 0, errors);
                }
                String className = absolute.getFileName().toString().replace(".java", "");
                command = new ArrayList<>(Arrays.asList(java));
                command.addAll(ProcessRunner.UTF8_OUTPUT);
                command.addAll(Arrays.asList("-cp", ".", className));
            } else {
                String python = findPython();
                if (python == null) {
                    return result(Status.NO_RUNTIME);
                }
                command = Arrays.asList(python, absolute.toString());
            }
            listener.phase(Phase.RUNNING);
            return execute(command, absolute.getParent(), listener);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return result(Status.STOPPED);
        } catch (IOException | RuntimeException e) {
            return isStopped() ? result(Status.STOPPED)
                    : new Outcome(Status.INTERNAL_ERROR, -1, 0, String.valueOf(e.getMessage()));
        }
    }

    /** Termina el proceso en curso y los que haya lanzado. {@link #run} devuelve STOPPED cuando se cierran. */
    public void stop() {
        Process current;
        synchronized (this) {
            stopped = true;
            current = process;
        }
        if (current != null) {
            kill(current);
        }
    }

    private synchronized boolean isStopped() {
        return stopped;
    }

    private Process start(ProcessBuilder builder) throws IOException {
        synchronized (this) {
            if (stopped) {
                throw new IOException("stopped");
            }
            process = builder.start();
            return process;
        }
    }

    private static void kill(Process target) {
        target.descendants().forEach(ProcessHandle::destroyForcibly);
        target.destroyForcibly();
    }

    private static Outcome result(Status status) {
        return new Outcome(status, -1, 0, "");
    }

    private Outcome execute(List<String> command, Path dir, Listener listener)
            throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(dir.toFile());
        // Python: salida en UTF-8 y sin búfer, para verla en el momento en que se imprime.
        builder.environment().put("PYTHONIOENCODING", "utf-8");
        builder.environment().put("PYTHONUNBUFFERED", "1");
        long start = System.nanoTime();
        Process running = start(builder);
        running.getOutputStream().close();
        Thread out = pump(running.getInputStream(), false, listener);
        Thread err = pump(running.getErrorStream(), true, listener);

        // La lectura va en otros hilos: así el límite de tiempo se cumple aunque el programa no termine nunca.
        boolean finished = running.waitFor(runTimeoutMs, TimeUnit.MILLISECONDS);
        long millis = (System.nanoTime() - start) / 1_000_000;
        if (!finished) {
            kill(running);
            running.waitFor(ProcessRunner.READ_GRACE_MS, TimeUnit.MILLISECONDS);
        }
        out.join(ProcessRunner.READ_GRACE_MS);
        err.join(ProcessRunner.READ_GRACE_MS);
        if (isStopped()) {
            return new Outcome(Status.STOPPED, -1, millis, "");
        }
        if (!finished) {
            return new Outcome(Status.TIMEOUT, -1, millis, "");
        }
        int code = running.exitValue();
        return new Outcome(code == 0 ? Status.OK : Status.RUNTIME_ERROR, code, millis, "");
    }

    private static Thread pump(InputStream in, boolean error, Listener listener) {
        Thread thread = new Thread(() -> {
            char[] chunk = new char[4096];
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                int n;
                while ((n = reader.read(chunk)) != -1) {
                    listener.output(error, new String(chunk, 0, n));
                }
            } catch (IOException ignored) {
                // El proceso se cerró: ya se entregó lo leído.
            }
        }, "onlicode-output");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    /**
     * Compila una copia temporal con los imports habituales añadidos. El archivo del usuario no se modifica,
     * así que se puede seguir escribiendo y guardando mientras compila.
     * Devuelve los mensajes del compilador, o null si compiló.
     */
    private String compile(String javac, Path file) throws IOException, InterruptedException {
        Path temp = Files.createTempDirectory("onlicode-");
        try {
            String name = file.getFileName().toString();
            String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Files.write(temp.resolve(name), CodeRunner.prepare(source, Language.JAVA).getBytes(StandardCharsets.UTF_8));

            String projectDir = file.getParent().toString();
            ProcessBuilder builder = new ProcessBuilder(
                    javac, "-J-Dfile.encoding=UTF-8", "-encoding", "UTF-8", "-cp", projectDir, "-d", projectDir, name);
            builder.directory(temp.toFile());
            builder.redirectErrorStream(true);
            Process compiling = start(builder);
            compiling.getOutputStream().close();
            StringBuilder messages = new StringBuilder();
            Thread reader = pump(compiling.getInputStream(), true, new Listener() {
                @Override
                public void phase(Phase phase) {
                    // El compilador solo entrega texto.
                }

                @Override
                public void output(boolean error, String text) {
                    synchronized (messages) {
                        messages.append(text);
                    }
                }
            });
            boolean finished = compiling.waitFor(COMPILE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (!finished) {
                kill(compiling);
            }
            reader.join(ProcessRunner.READ_GRACE_MS);
            synchronized (messages) {
                if (!finished) {
                    return messages + Texts.get("engine.compileTimeout");
                }
                return compiling.exitValue() == 0 ? null : messages.toString();
            }
        } finally {
            ProcessRunner.deleteRecursively(temp);
        }
    }

    private static String findJavac() {
        String javaHome = System.getProperty("java.home");
        if (javaHome != null) {
            Path home = Paths.get(javaHome);
            Path javac = home.resolve("bin").resolve("javac.exe");
            if (Files.isRegularFile(javac)) return javac.toString();
            javac = home.resolve("bin").resolve("javac");
            if (Files.isRegularFile(javac)) return javac.toString();
            if (home.getParent() != null) {
                javac = home.getParent().resolve("bin").resolve("javac.exe");
                if (Files.isRegularFile(javac)) return javac.toString();
                javac = home.getParent().resolve("bin").resolve("javac");
                if (Files.isRegularFile(javac)) return javac.toString();
            }
        }
        String envHome = System.getenv("JAVA_HOME");
        if (envHome != null) {
            Path javac = Paths.get(envHome).resolve("bin").resolve("javac.exe");
            if (Files.isRegularFile(javac)) return javac.toString();
            javac = Paths.get(envHome).resolve("bin").resolve("javac");
            if (Files.isRegularFile(javac)) return javac.toString();
        }
        if (canRun("javac", "-version")) return "javac";
        return null;
    }

    private static String findJava() {
        String javaHome = System.getProperty("java.home");
        if (javaHome != null) {
            Path java = Paths.get(javaHome).resolve("bin").resolve("java.exe");
            if (Files.isRegularFile(java)) return java.toString();
            java = Paths.get(javaHome).resolve("bin").resolve("java");
            if (Files.isRegularFile(java)) return java.toString();
        }
        String envHome = System.getenv("JAVA_HOME");
        if (envHome != null) {
            Path java = Paths.get(envHome).resolve("bin").resolve("java.exe");
            if (Files.isRegularFile(java)) return java.toString();
            java = Paths.get(envHome).resolve("bin").resolve("java");
            if (Files.isRegularFile(java)) return java.toString();
        }
        if (canRun("java", "-version")) return "java";
        return null;
    }

    private static String findPython() {
        for (String cmd : new String[]{"python3", "python", "py"}) {
            if (canRun(cmd, "--version")) return cmd;
        }
        return null;
    }

    private static boolean canRun(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).start();
            boolean ok = p.waitFor(5_000, TimeUnit.MILLISECONDS);
            return ok && p.exitValue() == 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException e) {
            return false;
        }
    }
}
