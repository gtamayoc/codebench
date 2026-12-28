package codebench.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Estadísticas de una serie de mediciones: mediana, mínimo, máximo y desviación típica muestral. */
public final class Stats {

    /** Resumen de una serie. Si la serie está vacía, todos los valores son NaN. */
    public static final class Summary {
        private final double median;
        private final double min;
        private final double max;
        private final double stddev;

        Summary(double median, double min, double max, double stddev) {
            this.median = median;
            this.min = min;
            this.max = max;
            this.stddev = stddev;
        }

        public double getMedian() {
            return median;
        }

        public double getMin() {
            return min;
        }

        public double getMax() {
            return max;
        }

        public double getStddev() {
            return stddev;
        }
    }

    private Stats() {
    }

    public static Summary of(List<Double> values) {
        if (values.isEmpty()) {
            return new Summary(Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        double median = n % 2 == 1
                ? sorted.get(n / 2)
                : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        double mean = 0;
        for (double v : sorted) {
            mean += v;
        }
        mean /= n;
        double squares = 0;
        for (double v : sorted) {
            squares += (v - mean) * (v - mean);
        }
        // Desviación muestral (n - 1); con una sola medición no hay dispersión que medir.
        double stddev = n > 1 ? Math.sqrt(squares / (n - 1)) : 0;
        return new Summary(median, sorted.get(0), sorted.get(n - 1), stddev);
    }
}
