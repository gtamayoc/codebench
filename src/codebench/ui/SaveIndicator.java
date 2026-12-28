package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JLabel;
import javax.swing.Timer;

/**
 * Mensaje de guardado de la barra de estado de OnliCode. Solo habla cuando hay algo que decir: «Guardado» unos
 * segundos tras guardar y «No se pudo guardar» hasta que se resuelva. Los cambios pendientes no se anuncian: los
 * indica el punto de la pestaña del archivo.
 */
final class SaveIndicator {

    enum State { IDLE, SAVED, ERROR }

    private final JLabel label;
    private final Timer timer;
    private State state = State.IDLE;

    SaveIndicator(JLabel label, int savedMillis) {
        this.label = label;
        timer = new Timer(savedMillis, e -> {
            if (state == State.SAVED) {
                reset();
            }
        });
        timer.setRepeats(false);
    }

    State state() {
        return state;
    }

    /** Se guardó: «Guardado» durante un rato, y se calla. */
    void saved() {
        show(State.SAVED, "onlicode.saved", Theme.TEXT_MUTED);
        timer.restart();
    }

    /** No se pudo guardar: el aviso se queda hasta que un guardado salga bien o se cambie de archivo. */
    void failed() {
        timer.stop();
        show(State.ERROR, "onlicode.saveError", Theme.ERROR_TEXT);
    }

    /** Se editó el texto: «Guardado» ya no es cierto y se quita. Un error de guardado sigue, porque sigue sin resolverse. */
    void edited() {
        if (state == State.SAVED) {
            reset();
        }
    }

    /** Sin mensaje: al cambiar de archivo. */
    void reset() {
        timer.stop();
        state = State.IDLE;
        label.setText("");
    }

    private void show(State next, String key, java.awt.Color color) {
        state = next;
        label.setText(Texts.get(key));
        label.setForeground(color);
    }
}
