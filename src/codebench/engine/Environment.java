package codebench.engine;

import codebench.AppHome;
import codebench.i18n.Texts;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Lo que necesita una ejecución: lenguaje, JDK elegido, JDK que compila Kotlin y carpeta de librerías (lib\).
 * Run, Run All y Comparar reciben el mismo Environment, así que todos usan lo mismo.
 *
 * <p>Kotlin 2.5 necesita JDK 17 o posterior para ejecutar su compilador. El programa sigue ejecutándose con el JDK
 * elegido por el usuario (JDK 11 o posterior). Kotlin compila contra la API y el bytecode de ese JDK
 * ({@code -Xjdk-release}), igual que javac sin {@code --release}.
 */
public final class Environment {

    /** Versión mínima del JDK que ejecuta el compilador de Kotlin 2.5. */
    public static final int KOTLIN_COMPILER_MIN_JDK = 17;

    /** Desde JDK 9 kotlinc acepta {@code -Xjdk-release}. */
    private static final int MIN_RELEASE_OPTION = 9;

    /** Desde JDK 24 la JVM admite {@code --sun-misc-unsafe-memory-access} para silenciar sus avisos. */
    private static final int UNSAFE_OPTION_MIN_JDK = 24;

    private static final String KOTLIN_VERSION = "2.5.0";
    private static final String KOTLIN_COMPILER = "kotlin-compiler-" + KOTLIN_VERSION + ".jar";
    private static final String KOTLIN_STDLIB = "kotlin-stdlib-" + KOTLIN_VERSION + ".jar";

    private final Language language;
    private final Toolchain toolchain;
    private final Toolchain kotlinCompiler;
    private final Path libDir;

    public Environment(Language language, Toolchain toolchain) {
        this(language, toolchain, defaultKotlinCompiler(toolchain), AppHome.lib());
    }

    /** {@code kotlinCompiler}: JDK 17 o posterior que ejecuta el compilador de Kotlin; null si no hay ninguno. */
    public Environment(Language language, Toolchain toolchain, Toolchain kotlinCompiler) {
        this(language, toolchain, kotlinCompiler, AppHome.lib());
    }

    public Environment(Language language, Toolchain toolchain, Toolchain kotlinCompiler, Path libDir) {
        this.language = language;
        this.toolchain = toolchain;
        this.kotlinCompiler = kotlinCompiler;
        this.libDir = libDir.toAbsolutePath();
    }

    /** Si el JDK elegido ya sirve para compilar Kotlin, es el compilador; si no, no hay ninguno. */
    private static Toolchain defaultKotlinCompiler(Toolchain toolchain) {
        return toolchain != null && toolchain.getMajorVersion() >= KOTLIN_COMPILER_MIN_JDK ? toolchain : null;
    }

    public Language getLanguage() {
        return language;
    }

    /** JDK que ejecuta el programa: el elegido por el usuario. */
    public Toolchain getToolchain() {
        return toolchain;
    }

    /** JDK que ejecuta el compilador: el elegido en Java; en Kotlin, uno de JDK 17 o posterior. */
    public Toolchain getCompilerToolchain() {
        return language == Language.KOTLIN ? kotlinCompiler : toolchain;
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
            if (kotlinCompiler == null || !kotlinCompiler.isValid()) {
                return Texts.get("engine.noKotlinJdk");
            }
            for (String jar : new String[]{KOTLIN_COMPILER, KOTLIN_STDLIB}) {
                if (!libDir.resolve(jar).toFile().isFile()) {
                    return Texts.format("engine.missingKotlin", jar);
                }
            }
        }
        return "";
    }

    /**
     * Opciones de kotlinc que dan a Kotlin la API y el bytecode del JDK que ejecuta el programa (la menor de los
     * dos JDK, porque kotlinc no admite un release mayor que el JDK que lo ejecuta).
     */
    List<String> kotlinReleaseArgs() {
        if (toolchain == null || kotlinCompiler == null) {
            return Collections.emptyList();
        }
        int release = Math.min(toolchain.getMajorVersion(), kotlinCompiler.getMajorVersion());
        return release >= MIN_RELEASE_OPTION
                ? Collections.singletonList("-Xjdk-release=" + release)
                : Collections.emptyList();
    }

    /**
     * Opción de la JVM que ejecuta kotlinc. JDK 24 avisa en stderr de cada uso de sun.misc.Unsafe, que kotlinc usa, y
     * esos avisos llegarían a la salida de compilación. Solo JDK 24 o posterior conoce la opción: en JDK 17 y 19 la
     * JVM no arranca si se pasa.
     */
    List<String> kotlinJvmArgs() {
        if (kotlinCompiler == null || kotlinCompiler.getMajorVersion() < UNSAFE_OPTION_MIN_JDK) {
            return Collections.emptyList();
        }
        return Collections.singletonList("--sun-misc-unsafe-memory-access=allow");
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
