package codebench.engine;

import codebench.storage.Json;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Runs inside the child JVM, once per typed case. */
public final class TypedRuntime {
    private TypedRuntime() {}

    public static void main(String[] args) throws Exception {
        Map<?, ?> data = (Map<?, ?>) Json.parse(Files.readString(Paths.get(args[0])));
        ProblemSignature signature = ProblemSignature.fromMap((Map<?, ?>) data.get("signature"));
        List<?> input = (List<?>) data.get("arguments");
        Object[] values = new Object[input.size()];
        Class<?>[] types = new Class<?>[input.size()];
        for (int i = 0; i < values.length; i++) {
            types[i] = javaType(signature.types.get(i));
            values[i] = convert(input.get(i), types[i]);
        }
        Class<?> solution = Class.forName((String) data.get("class"));
        Constructor<?> constructor = solution.getDeclaredConstructor();
        constructor.setAccessible(true);
        Method method = solution.getDeclaredMethod((String) data.get("method"), types);
        method.setAccessible(true);
        long start = System.nanoTime();
        Object returned = method.invoke(constructor.newInstance(), values);
        long elapsed = System.nanoTime() - start;
        Object result = signature.observedArgument < 0 ? returned : values[signature.observedArgument];
        Object output = serialize(result, signature.resultType());
        long heap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        Files.writeString(Paths.get("result.txt"), elapsed + "\n" + heap + "\n" + Json.write(output));
    }

    static Class<?> javaType(String type) throws ClassNotFoundException {
        switch (type) {
            case "int": return int.class;
            case "boolean": return boolean.class;
            case "String": return String.class;
            case "int[]": return int[].class;
            case "boolean[]": return boolean[].class;
            case "String[]": return String[].class;
            default: return Class.forName(type);
        }
    }

    private static Object node(Class<?> type, Object value) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor(int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(((Number) value).intValue());
    }

    private static Field field(Object node, String name) throws Exception {
        Field field = node.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static Object convert(Object input, Class<?> type) throws Exception {
        if (type == int.class) return ((Number) input).intValue();
        if (type == boolean.class || type == String.class) return input;
        List<?> list = (List<?>) input;
        if (type.isArray()) {
            Object array = Array.newInstance(type.getComponentType(), list.size());
            for (int i = 0; i < list.size(); i++) Array.set(array, i, convert(list.get(i), type.getComponentType()));
            return array;
        }
        if (list.isEmpty() || list.get(0) == null) return null;
        Object root = node(type, list.get(0));
        if (type.getSimpleName().equals("ListNode")) {
            Object tail = root;
            for (int i = 1; i < list.size(); i++) {
                Object next = node(type, list.get(i));
                field(tail, "next").set(tail, next);
                tail = next;
            }
        } else {
            Queue<Object> pending = new ArrayDeque<>();
            pending.add(root);
            int index = 1;
            while (!pending.isEmpty() && index < list.size()) {
                Object parent = pending.remove();
                for (String side : Arrays.asList("left", "right")) {
                    if (index >= list.size()) break;
                    Object value = list.get(index++);
                    if (value != null) {
                        Object child = node(type, value);
                        field(parent, side).set(parent, child);
                        pending.add(child);
                    }
                }
            }
        }
        return root;
    }

    static Object serialize(Object value, String type) throws Exception {
        if (type.endsWith("[]")) {
            List<Object> values = new ArrayList<>();
            for (int i = 0; i < Array.getLength(value); i++) values.add(Array.get(value, i));
            return values;
        }
        if (!type.equals("ListNode") && !type.equals("TreeNode")) return value;
        List<Object> values = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Queue<Object> pending = new LinkedList<>();
        if (value != null) pending.add(value);
        while (!pending.isEmpty()) {
            Object current = pending.remove();
            if (current == null) { values.add(null); continue; }
            if (!seen.add(current)) throw new IllegalArgumentException("Cycle / ciclo");
            values.add(field(current, "val").get(current));
            if (type.equals("ListNode")) {
                Object next = field(current, "next").get(current);
                if (next != null) pending.add(next);
            } else {
                pending.add(field(current, "left").get(current));
                pending.add(field(current, "right").get(current));
            }
        }
        if (type.equals("TreeNode")) {
            while (!values.isEmpty() && values.get(values.size() - 1) == null) values.remove(values.size() - 1);
        }
        return values;
    }
}
