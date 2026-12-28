package codebench.storage;

import codebench.i18n.Texts;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Comprueba nombres de archivo antes de usarlos, para explicar el problema en vez de fallar sin avisar. */
public final class FileNames {

    private static final String FORBIDDEN = "<>:\"|?*\\/";
    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9"));

    private FileNames() {
    }

    /** Problema de un nombre simple (sin carpetas), o null si es válido en Windows. */
    public static String problem(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || FORBIDDEN.indexOf(c) >= 0) {
                return Texts.format("name.forbidden", String.valueOf(c < 32 ? ' ' : c));
            }
        }
        if (name.isEmpty() || name.endsWith(".") || name.endsWith(" ")) {
            return Texts.get("name.ending");
        }
        int dot = name.indexOf('.');
        String base = (dot < 0 ? name : name.substring(0, dot)).trim().toLowerCase(Locale.ROOT);
        return RESERVED.contains(base) ? Texts.format("name.reserved", base.toUpperCase(Locale.ROOT)) : null;
    }

    /** Igual que {@link #problem}, pero admite subcarpetas ("util/Datos.java"). No permite salir con "..". */
    public static String problemWithPath(String path) {
        for (String part : path.split("[\\\\/]", -1)) {
            String problem = problem(part);
            if (problem != null) {
                return problem;
            }
        }
        return null;
    }
}
