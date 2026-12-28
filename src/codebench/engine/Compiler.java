package codebench.engine;

import codebench.i18n.Texts;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Compila fuentes Java o Kotlin con el JDK elegido, en un proceso aparte.
 * Usa javaw para no abrir ventanas de consola.
 */
final class Compiler {

    private static final long COMPILE_TIMEOUT_MS = 60_000L;

    /** Resultado de compilar: éxito y el texto del compilador (errores y advertencias con línea). */
    static final class Result {
        final boolean success;
        final String messages;

        Result(boolean success, String messages) {
            this.success = success;
            this.messages = messages;
        }
    }

    private Compiler() {
    }

    static Result compile(Environment env, Path dir, List<Path> sources) throws IOException {
        List<String> cmd = new ArrayList<>();
        cmd.add(env.getCompilerToolchain().javaw().toString());
        // Los mensajes citan el código: sin esto los acentos salían dañados en la consola.
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.addAll(ProcessRunner.UTF8_OUTPUT);
        if (env.getLanguage() == Language.KOTLIN) {
            cmd.addAll(env.kotlinJvmArgs());
            cmd.add("-Xmx512m");
            cmd.add("-cp");
            cmd.add(env.kotlinCompilerClasspath());
            cmd.add("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler");
            cmd.add("-no-stdlib");
            cmd.add("-no-reflect");
            cmd.add("-jdk-home");
            cmd.add(env.getCompilerToolchain().getHome().toString());
            cmd.addAll(env.kotlinReleaseArgs());
            cmd.add("-cp");
            cmd.add(env.kotlinStdlibJar().toString());
        } else {
            cmd.add("-m");
            cmd.add("jdk.compiler/com.sun.tools.javac.Main");
            cmd.add("-encoding");
            cmd.add("UTF-8");
        }
        cmd.add("-d");
        cmd.add(dir.toString());
        for (Path source : sources) {
            cmd.add(source.toString());
        }
        ProcessRunner.Output out = ProcessRunner.run(cmd, dir, COMPILE_TIMEOUT_MS);
        if (out.timedOut) {
            return new Result(false, Texts.get("engine.compileTimeout") + "\n");
        }
        // Se quita la carpeta temporal de la ruta: el usuario solo necesita el nombre del archivo.
        String text = (out.stderr + out.stdout).replace(dir.toString() + "\\", "").trim();
        return new Result(out.exitCode == 0, text.isEmpty() ? "" : text + "\n");
    }
}
