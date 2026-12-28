package codebench.engine;

import codebench.AppHome;
import codebench.i18n.Texts;

import java.nio.file.Path;

/**
 * Lo que necesita una ejecución: lenguaje, JDK elegido y carpeta de librerías (lib\).
 * Run, Run All y Comparar reciben el mismo Environment, así que todos usan lo mismo.
 */
public final class Environment {

    private static final String KOTLIN_VERSION = "2.4.21";
    private static final String KOTLIN_COMPILER = "kotlin-compiler-" + KOTLIN_VERSION + ".jar";
    private static final String KOTLIN_STDLIB = "kotlin-stdlib-" + KOTLIN_VERSION + ".jar";

    private final Language language;
    private final Toolchain toolchain;
    private final Path libDir;

    public Environment(Language language, Toolchain toolchain) {
        this(language, toolchain, AppHome.lib());
    }

    public Environment(Language language, Toolchain toolchain, Path libDir) {
        this.language = language;
        this.toolchain = toolchain;
        this.libDir = libDir.toAbsolutePath();
    }

    public Language getLanguage() {
        return language;
    }

    public Toolchain getToolchain() {
        return toolchain;
    }

    /** Qué falta para compilar, o cadena vacía si todo está listo. */
    public String missingPiece() {
        if (toolchain == null) {
            return Texts.get("engine.noJdk");
        }
        if (!toolchain.isValid()) {
            return Texts.format("engine.invalidJdk", toolchain.getHome());
        }
        if (language == Language.KOTLIN) {
            for (String jar : new String[]{KOTLIN_COMPILER, KOTLIN_STDLIB}) {
                if (!libDir.resolve(jar).toFile().isFile()) {
                    return Texts.format("engine.missingKotlin", jar);
                }
            }
        }
        return "";
    }

    /** Classpath del compilador de Kotlin: todo lib\ (el compilador necesita sus dependencias). */
    String kotlinCompilerClasspath() {
        return libDir + "\\*";
    }

    Path kotlinStdlibJar() {
        return libDir.resolve(KOTLIN_STDLIB);
    }

    /** Classpath para ejecutar: la carpeta de clases y, en Kotlin, la librería estándar. */
    String runClasspath(Path classesDir) {
        String cp = classesDir.toString();
        return language == Language.KOTLIN ? cp + ";" + kotlinStdlibJar() : cp;
    }
}
