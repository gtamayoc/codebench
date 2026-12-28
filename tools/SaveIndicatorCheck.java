package codebench.ui;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;

/**
 * El mensaje de guardado de OnliCode solo habla cuando hace falta: «Guardado» un momento tras guardar, nada mientras
 * hay cambios pendientes, y el error hasta que se resuelva.
 *
 *   java -Djava.awt.headless=true -cp "build/verify;assets;lib/*" codebench.ui.SaveIndicatorCheck
 * Sale con código 0 si todo pasa; con 1 si algo falla.
 */
public final class SaveIndicatorCheck {

    private static final int SAVED_MS = 120;

    public static void main(String[] args) throws Exception {
        Theme.install();
        JLabel label = new JLabel();
        SaveIndicator[] indicator = new SaveIndicator[1];
        run(() -> {
            indicator[0] = new SaveIndicator(label, SAVED_MS);
            expect(indicator[0].state() == SaveIndicator.State.IDLE && label.getText().isEmpty(), "empieza callado");
            indicator[0].saved();
            expect(indicator[0].state() == SaveIndicator.State.SAVED && !label.getText().isEmpty(), "tras guardar dice «Guardado»");
        });
        Thread.sleep(SAVED_MS * 4);
        run(() -> expect(indicator[0].state() == SaveIndicator.State.IDLE && label.getText().isEmpty(),
                "«Guardado» desaparece solo"));

        run(() -> {
            indicator[0].saved();
            indicator[0].edited();
            expect(indicator[0].state() == SaveIndicator.State.IDLE && label.getText().isEmpty(),
                    "editar quita «Guardado» al momento");
            indicator[0].edited();
            expect(label.getText().isEmpty(), "editar sin mensaje no dice nada");
        });

        run(() -> {
            indicator[0].failed();
            expect(indicator[0].state() == SaveIndicator.State.ERROR && !label.getText().isEmpty(), "el error se muestra");
            indicator[0].edited();
            expect(indicator[0].state() == SaveIndicator.State.ERROR, "editar no quita el error: sigue sin resolverse");
        });
        Thread.sleep(SAVED_MS * 4);
        run(() -> {
            expect(indicator[0].state() == SaveIndicator.State.ERROR && !label.getText().isEmpty(), "el error no caduca solo");
            indicator[0].saved();
            expect(indicator[0].state() == SaveIndicator.State.SAVED, "un guardado correcto sustituye al error");
            indicator[0].failed();
            indicator[0].reset();
            expect(indicator[0].state() == SaveIndicator.State.IDLE && label.getText().isEmpty(),
                    "al cambiar de archivo no queda nada");
        });
        System.out.println("OK SaveIndicatorCheck");
    }

    private static void run(Runnable work) throws Exception {
        Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                work.run();
            } catch (Throwable e) {
                failure[0] = e;
            }
        });
        if (failure[0] instanceof Error) {
            throw (Error) failure[0];
        }
        if (failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
    }

    private static void expect(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
