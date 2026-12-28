package codebench.ui;

import codebench.i18n.Texts;

/**
 * El resultado de una ejecución de casos en Leet dice cada cosa en su sitio, sin ventana: el resumen completo solo
 * en la franja de resultados, un estado breve en el indicador y «Listo» en la barra inferior. Se prueba en español
 * y en inglés, con un caso, con todos los casos, con aciertos y con fallos.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.RunOutcomeCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class RunOutcomeCheck {

    private static final int BRIEF = 16;

    public static void main(String[] args) {
        String original = Texts.getLanguage();
        try {
            for (String language : new String[] {"es", "en"}) {
                Texts.setLanguage(language);
                check(language);
            }
        } finally {
            Texts.setLanguage(original);
        }
        System.out.println("OK RunOutcomeCheck");
    }

    private static void check(String language) {
        Object[][] runs = {{1, 1, "Case 1"}, {0, 1, "Case 1"}, {3, 3, null}, {2, 3, null}, {0, 4, null}};
        for (Object[] run : runs) {
            int passed = (Integer) run[0];
            int total = (Integer) run[1];
            String scope = (String) run[2];
            RunOutcome outcome = RunOutcome.tests(passed, total, scope);
            String label = language + " " + passed + "/" + total + (scope == null ? "" : " «" + scope + "»") + ": ";

            // La franja lleva el resumen completo: los números y, si fue un solo caso, su nombre.
            String summary = outcome.summary();
            expect(summary.contains(String.valueOf(passed)) && summary.contains(String.valueOf(total)),
                    label + "el resumen lleva los casos aprobados y el total: " + summary);
            expect(scope == null || summary.contains(scope), label + "el resumen nombra el caso: " + summary);

            // El indicador lleva un estado breve que no repite el resumen.
            String indicator = outcome.indicatorText();
            expect(!indicator.isEmpty() && indicator.length() <= BRIEF, label + "estado breve: «" + indicator + "»");
            expect(!summary.contains(indicator) || summary.length() > indicator.length() * 2,
                    label + "el indicador no repite el resumen");
            expect(indicator.chars().noneMatch(Character::isDigit), label + "el indicador no lleva números");
            expect(scope == null || !indicator.contains(scope), label + "el indicador no nombra el caso");
            boolean all = passed == total;
            expect(outcome.allPassed() == all, label + "allPassed");
            expect(outcome.icon() == (all ? StateIcon.OK : StateIcon.ERROR), label + "icono");
            expect(indicator.equals(Texts.get(all ? "result.passed" : "status.testsFailed")),
                    label + "estado de " + (all ? "aprobado" : "fallo"));

            // La barra inferior no repite nada: vuelve a «Listo».
            String statusBar = RunOutcome.statusBarText();
            expect(statusBar.equals(Texts.get("status.ready")), label + "la barra inferior dice «Listo»");
            expect(!statusBar.contains(summary) && !summary.contains(statusBar), label + "la barra no repite el resumen");
        }
        expect(!Texts.get("status.testsFailed").equals(Texts.get("result.passed")), language + ": estados distintos");
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
