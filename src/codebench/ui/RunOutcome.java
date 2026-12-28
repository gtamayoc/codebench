package codebench.ui;

import codebench.i18n.Texts;

/**
 * Qué dice cada parte de la ventana de Leet cuando termina una ejecución de casos. El resumen completo («Solo el caso
 * «Case 1»: 1 de 1 casos locales aprobados») va solo en la franja de resultados; el indicador junto a las pestañas
 * lleva un icono y un estado breve, y la barra inferior no lo repite.
 */
final class RunOutcome {

    private final boolean allPassed;
    private final String banner;

    private RunOutcome(boolean allPassed, String banner) {
        this.allPassed = allPassed;
        this.banner = banner;
    }

    /** {@code caseScope} es el nombre del caso si solo se probó una fila; {@code null} si se probaron todas. */
    static RunOutcome tests(int passed, int total, String caseScope) {
        String summary = caseScope == null ? Texts.format("tests.localSummary", passed, total)
                : Texts.format("tests.scopeOne", caseScope, passed, total);
        return new RunOutcome(passed == total, summary);
    }

    boolean allPassed() {
        return allPassed;
    }

    /** Resumen completo, para la franja de resultados y el final del listado de resultados. */
    String summary() {
        return banner;
    }

    StateIcon icon() {
        return allPassed ? StateIcon.OK : StateIcon.ERROR;
    }

    /** Estado breve del indicador de ejecución: «Aprobado» o «Falló». */
    String indicatorText() {
        return Texts.get(allPassed ? "result.passed" : "status.testsFailed");
    }

    /** La barra inferior vuelve a «Listo»: el resultado ya está a la vista en la franja. */
    static String statusBarText() {
        return Texts.get("status.ready");
    }
}
