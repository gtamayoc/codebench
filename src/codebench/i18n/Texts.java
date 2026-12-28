package codebench.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * Acceso a los textos traducidos.
 *
 * El idioma base es español: se usa Locale.ROOT (que lee Messages.java), no el idioma del sistema,
 * para que un Windows en inglés no cambie el español por error. El idioma elegido por el usuario
 * se guarda en la configuración y se aplica al arrancar la aplicación.
 */
public final class Texts {

    private static final String BUNDLE = "codebench.i18n.Messages";
    /*
     * Referencias de clase: obligan a javac a compilar los paquetes de textos, que se cargan por nombre.
     * Sin estas líneas, el compilador (con -sourcepath) no los incluiría y la app fallaría al arrancar.
     */
    @SuppressWarnings("unused")
    private static final Class<?>[] TEXT_BUNDLES = {Messages.class, Messages_en.class};

    private static ResourceBundle bundle = load(Locale.ROOT);
    private static String code = "es";

    private Texts() {
    }

    /** Códigos de idioma soportados. Un código desconocido usa español. */
    public static void setLanguage(String languageCode) {
        code = "en".equalsIgnoreCase(languageCode) ? "en" : "es";
        bundle = load("en".equals(code) ? Locale.ENGLISH : Locale.ROOT);
    }

    public static String getLanguage() {
        return code;
    }

    public static String get(String key) {
        return bundle.getString(key);
    }

    /** Texto con valores: {0}, {1}… Las comillas simples deben escribirse como ''. */
    public static String format(String key, Object... args) {
        return new MessageFormat(bundle.getString(key), Locale.ROOT).format(args);
    }

    private static ResourceBundle load(Locale locale) {
        return ResourceBundle.getBundle(BUNDLE, locale);
    }
}
