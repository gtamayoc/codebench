package codebench.engine;

import codebench.i18n.Texts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Generador de casos de datos para firmas con enteros y arreglos de enteros.
 *
 * Con la misma firma, semilla y límites produce exactamente las mismas entradas. La entrada se escribe
 * como «nombre = valor» y no depende del lenguaje: así Java y Kotlin reciben los mismos datos.
 * Cada caso guarda en {@link TestCase#provenance} la semilla, los límites y la referencia que calculará
 * su esperado. El esperado lo calcula esa referencia; si falla, el caso queda sin esperado.
 */
public final class CaseGenerator {

    public static final int MAX_COUNT = 50;
    public static final int MAX_SIZE = 1000;
    public static final int MAX_ABS_VALUE = 1_000_000_000;

    /** Tipos de array que se pueden generar. El orden del enum define el orden de sorteo. */
    public enum Kind {
        RANDOM("gen.kind.random"),
        SORTED("gen.kind.sorted"),
        REVERSED("gen.kind.reversed"),
        REPEATED("gen.kind.repeated"),
        SIGNS("gen.kind.signs"),
        EXTREME("gen.kind.extreme");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        public String label() {
            return Texts.get(key);
        }
    }

    /** Parámetros de generación. Los límites ya deben estar validados con {@link #validate}. */
    public static final class Settings {
        final long seed;
        final int count;
        final int minSize;
        final int maxSize;
        final int minValue;
        final int maxValue;
        final Set<Kind> kinds;

        public Settings(long seed, int count, int minSize, int maxSize, int minValue, int maxValue,
                        Set<Kind> kinds) {
            this.seed = seed;
            this.count = count;
            this.minSize = minSize;
            this.maxSize = maxSize;
            this.minValue = minValue;
            this.maxValue = maxValue;
            this.kinds = EnumSet.copyOf(kinds);
        }
    }

    private CaseGenerator() {
    }

    /**
     * Clave del mensaje si la firma no admite generación (nula, sin parámetros o con otros tipos),
     * o null si la admite.
     */
    public static String unsupported(ProblemSignature signature) {
        if (signature == null || signature.names.isEmpty()) {
            return "gen.unsupported";
        }
        for (String type : signature.types) {
            if (!type.equals("int") && !type.equals("int[]")) {
                return "gen.unsupported";
            }
        }
        return null;
    }

    /**
     * Comprueba los límites. Devuelve la clave del mensaje de error (en Texts) o null si son válidos.
     */
    public static String validate(int count, int minSize, int maxSize, int minValue, int maxValue,
                                  Set<Kind> kinds) {
        if (kinds == null || kinds.isEmpty()) {
            return "gen.error.kinds";
        }
        if (count < 1 || count > MAX_COUNT) {
            return "gen.error.count";
        }
        if (minSize < 1 || maxSize > MAX_SIZE) {
            return "gen.error.size";
        }
        if (minSize > maxSize) {
            return "gen.error.order";
        }
        if (Math.abs(minValue) > MAX_ABS_VALUE || Math.abs(maxValue) > MAX_ABS_VALUE) {
            return "gen.error.value";
        }
        if (minValue > maxValue) {
            return "gen.error.order";
        }
        return null;
    }

    /**
     * Crea los casos de datos. Cada entrada tiene un valor por parámetro de la firma; el esperado queda
     * vacío y sin esperado hasta que la referencia lo calcule.
     *
     * @param referenceName nombre de la referencia, para la procedencia
     * @param referenceCode código de la referencia; su huella identifica la revisión usada
     */
    public static List<TestCase> generate(Settings s, ProblemSignature signature,
                                          String referenceName, String referenceCode) {
        if (unsupported(signature) != null) {
            throw new IllegalArgumentException(Texts.get("gen.unsupported"));
        }
        Random rng = new Random(s.seed);
        List<Kind> kinds = new ArrayList<>(s.kinds);
        String seedText = String.valueOf(s.seed);
        String provenance = Texts.format("gen.provenance", seedText, String.valueOf(s.minSize),
                String.valueOf(s.maxSize), String.valueOf(s.minValue), String.valueOf(s.maxValue),
                referenceName, revisionOf(referenceCode));
        List<TestCase> cases = new ArrayList<>();
        for (int i = 0; i < s.count; i++) {
            Kind kind = kinds.get(rng.nextInt(kinds.size()));
            StringBuilder input = new StringBuilder();
            for (int p = 0; p < signature.names.size(); p++) {
                if (p > 0) {
                    input.append(", ");
                }
                input.append(signature.names.get(p)).append(" = ");
                if (signature.types.get(p).equals("int")) {
                    input.append(randomValue(rng, s));
                } else {
                    input.append(list(build(kind, rng, s)));
                }
            }
            String name = Texts.format("gen.caseName", kind.label(), seedText, String.valueOf(i + 1));
            TestCase c = new TestCase(name, input.toString(), "");
            c.data = true;
            c.signature = signature;
            c.hasExpected = false;
            c.provenance = provenance;
            cases.add(c);
        }
        return cases;
    }

    /**
     * Identificador corto de una revisión del código. Cambia si cambia el código, así que un caso
     * generado sigue identificando la revisión que usó aunque el editor cambie después.
     */
    public static String revisionOf(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static int[] build(Kind kind, Random rng, Settings s) {
        int size = kind == Kind.EXTREME
                ? (rng.nextBoolean() ? s.minSize : s.maxSize)
                : s.minSize + rng.nextInt(s.maxSize - s.minSize + 1);
        int[] a = new int[size];
        switch (kind) {
            case SORTED:
                fillRandom(a, rng, s);
                Arrays.sort(a);
                break;
            case REVERSED:
                fillRandom(a, rng, s);
                Arrays.sort(a);
                reverse(a);
                break;
            case REPEATED: {
                // Pocos valores distintos repetidos: fuerza duplicados.
                int[] pool = new int[2 + rng.nextInt(2)];
                for (int k = 0; k < pool.length; k++) {
                    pool[k] = randomValue(rng, s);
                }
                for (int i = 0; i < size; i++) {
                    a[i] = pool[rng.nextInt(pool.length)];
                }
                break;
            }
            case SIGNS:
                // Mitad negativos y mitad positivos (si el rango lo permite), en orden aleatorio.
                for (int i = 0; i < size; i++) {
                    if (i % 2 == 0 && s.minValue < 0) {
                        a[i] = inRange(rng, s.minValue, Math.min(-1, s.maxValue));
                    } else if (i % 2 == 1 && s.maxValue > 0) {
                        a[i] = inRange(rng, Math.max(1, s.minValue), s.maxValue);
                    } else {
                        a[i] = randomValue(rng, s);
                    }
                }
                shuffle(a, rng);
                break;
            case EXTREME:
                // Solo los valores límite del rango.
                for (int i = 0; i < size; i++) {
                    a[i] = rng.nextBoolean() ? s.minValue : s.maxValue;
                }
                break;
            case RANDOM:
            default:
                fillRandom(a, rng, s);
                break;
        }
        return a;
    }

    private static void fillRandom(int[] a, Random rng, Settings s) {
        for (int i = 0; i < a.length; i++) {
            a[i] = randomValue(rng, s);
        }
    }

    private static int randomValue(Random rng, Settings s) {
        return inRange(rng, s.minValue, s.maxValue);
    }

    /** Entero uniforme en [min, max], con aritmética en long para no desbordar. */
    private static int inRange(Random rng, int min, int max) {
        long span = (long) max - min + 1;
        return (int) (min + (long) Math.floor(rng.nextDouble() * span));
    }

    private static void reverse(int[] a) {
        for (int i = 0, j = a.length - 1; i < j; i++, j--) {
            int t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    private static void shuffle(int[] a, Random rng) {
        for (int i = a.length - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            int t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    /** Lista en la notación de datos: {@code [2,7,11,15]}. */
    private static String list(int[] values) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                b.append(',');
            }
            b.append(values[i]);
        }
        return b.append(']').toString();
    }
}
