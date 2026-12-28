package codebench.ui;

import javax.swing.SwingWorker;

/**
 * SwingWorker que se puede detener. A diferencia de {@code cancel(true)}, {@code done()} llega cuando el
 * trabajo ha terminado de verdad (proceso cerrado, carpeta temporal borrada) y no en el momento de pedirlo:
 * así no se puede iniciar otra ejecución mientras la anterior sigue cerrándose.
 */
abstract class StoppableWorker<T, V> extends SwingWorker<T, V> {

    private Thread thread;
    private boolean stopped;

    /** El trabajo, fuera del hilo de eventos. Al detenerlo se interrumpe su hilo. */
    protected abstract T work() throws Exception;

    @Override
    protected final T doInBackground() throws Exception {
        synchronized (this) {
            if (stopped) {
                return null;
            }
            thread = Thread.currentThread();
        }
        try {
            return work();
        } finally {
            synchronized (this) {
                thread = null;
                // Los hilos de SwingWorker se reutilizan: no debe quedar la marca de interrupción.
                Thread.interrupted();
            }
        }
    }

    final synchronized void stop() {
        stopped = true;
        if (thread != null) {
            thread.interrupt();
        }
    }

    final synchronized boolean isStopped() {
        return stopped;
    }
}
