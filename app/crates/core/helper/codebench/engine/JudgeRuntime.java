package codebench.engine;

import codebench.storage.Json;
import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Runs inside the child JVM: many typed cases, one after another, in a single process.
 * Arguments: suite file, inputs file (one JSON array per line), results file, first case, keep going after an error.
 * Each result is a line: index, status, nanoseconds, heap bytes and a JSON value (the answer or the message).
 */
public final class JudgeRuntime {
    private static final Object LOCK = new Object();
    /** Room for the first call, which also loads and compiles the classes. */
    private static final long WARM_UP_NANOS = 1_000_000_000L;
    private static final int MAX_MESSAGE = 2000;

    private static OutputStream results;
    private static int current;
    private static boolean armed;
    private static long started;
    private static long limit;

    private JudgeRuntime() {}

    public static void main(String[] args) throws Exception {
        Map<?, ?> suite = (Map<?, ?>) Json.parse(Files.readString(Paths.get(args[0])));
        results = new FileOutputStream(args[2]);
        int first = Integer.parseInt(args[3]);
        boolean keepGoing = Boolean.parseBoolean(args[4]);
        long caseLimit = ((Number) suite.get("limitMs")).longValue() * 1_000_000L;
        ProblemSignature signature = ProblemSignature.fromMap((Map<?, ?>) suite.get("signature"));
        Class<?>[] types = new Class<?>[signature.types.size()];
        Constructor<?> constructor;
        Method method;
        try {
            for (int i = 0; i < types.length; i++) types[i] = TypedRuntime.javaType(signature.types.get(i));
            // Not initialized yet: an endless static block must run under the watchdog.
            Class<?> solution = Class.forName((String) suite.get("class"), false, JudgeRuntime.class.getClassLoader());
            constructor = solution.getDeclaredConstructor();
            constructor.setAccessible(true);
            method = solution.getDeclaredMethod((String) suite.get("method"), types);
            method.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            report(-1, "SETUP", 0, -1, e.toString());
            return;
        }
        watch();
        try (BufferedReader inputs = Files.newBufferedReader(Paths.get(args[1]))) {
            String line;
            for (int index = 0; (line = inputs.readLine()) != null; index++) {
                if (index < first) continue;
                current = index;
                if (index == first) {
                    limit = caseLimit + WARM_UP_NANOS;
                    try {
                        call(constructor, method, signature, types, line);
                    } catch (Throwable ignored) {
                        // The measured call reports it.
                    }
                    disarm();
                }
                limit = caseLimit;
                if (!run(index, constructor, method, signature, types, line) && !keepGoing) break;
            }
        }
        // Threads left behind by the solution must not keep the process alive.
        Runtime.getRuntime().halt(0);
    }

    /** Runs one case and reports it. False if it did not return a value in time. */
    private static boolean run(int index, Constructor<?> constructor, Method method, ProblemSignature signature,
                               Class<?>[] types, String line) {
        try {
            Object[] answer = call(constructor, method, signature, types, line);
            long elapsed = (Long) answer[0];
            if (elapsed > limit) {
                report(index, "TIMEOUT", elapsed, -1, "");
                Runtime.getRuntime().halt(0);
            }
            Runtime runtime = Runtime.getRuntime();
            long heap = runtime.totalMemory() - runtime.freeMemory();
            report(index, "OK", elapsed, heap, answer[1]);
            return true;
        } catch (Throwable thrown) {
            disarm();
            Throwable cause = thrown;
            while (cause instanceof InvocationTargetException && cause.getCause() != null) cause = cause.getCause();
            String status = cause instanceof OutOfMemoryError ? "MEMORY"
                    : cause.getClass() == IllegalArgumentException.class ? "INVALID" : "ERROR";
            report(index, status, 0, -1, describe(cause, method.getDeclaringClass().getName()));
            return false;
        }
    }

    /** Nanoseconds and the answer as plain data. Only the call to the method counts towards the limit. */
    private static Object[] call(Constructor<?> constructor, Method method, ProblemSignature signature,
                                 Class<?>[] types, String line) throws Exception {
        List<?> input = (List<?>) Json.parse(line);
        Object[] values = new Object[types.length];
        for (int i = 0; i < types.length; i++) values[i] = TypedRuntime.convert(input.get(i), types[i]);
        input = null;
        long start = System.nanoTime();
        synchronized (LOCK) {
            started = start;
            armed = true;
        }
        Object returned = method.invoke(constructor.newInstance(), values);
        long elapsed = System.nanoTime() - start;
        disarm();
        Object result = signature.observedArgument < 0 ? returned : values[signature.observedArgument];
        String type = signature.resultType();
        boolean node = type.equals("ListNode") || type.equals("TreeNode");
        return new Object[] {elapsed, result == null && !node ? null : TypedRuntime.serialize(result, type)};
    }

    private static void disarm() {
        synchronized (LOCK) {
            armed = false;
        }
    }

    /** An endless call cannot be interrupted: the process ends after reporting it. */
    private static void watch() {
        Thread watchdog = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(5);
                } catch (InterruptedException ignored) {
                    // Nobody interrupts it on purpose.
                }
                synchronized (LOCK) {
                    long elapsed = System.nanoTime() - started;
                    if (armed && elapsed > limit) {
                        try {
                            report(current, "TIMEOUT", elapsed, -1, "");
                        } finally {
                            Runtime.getRuntime().halt(0);
                        }
                    }
                }
            }
        }, "codebench-judge");
        watchdog.setDaemon(true);
        watchdog.setPriority(Thread.MAX_PRIORITY);
        watchdog.start();
    }

    private static String describe(Throwable cause, String solution) {
        String text = String.valueOf(cause);
        if (text.length() > MAX_MESSAGE) text = text.substring(0, MAX_MESSAGE) + "…";
        for (StackTraceElement element : cause.getStackTrace()) {
            if (element.getClassName().startsWith(solution) && element.getLineNumber() > 0) {
                return text + " (" + element.getFileName() + ":" + element.getLineNumber() + ")";
            }
        }
        return text;
    }

    private static void report(int index, String status, long nanos, long heap, Object value) {
        // Line breaks inside a text are escaped: the ones left are only layout.
        String json = Json.write(value).replace("\n", "");
        String line = index + "\t" + status + "\t" + nanos + "\t" + heap + "\t" + json + "\n";
        synchronized (LOCK) {
            try {
                results.write(line.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }
}
