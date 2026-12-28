package codebench.engine;

import codebench.storage.Json;
import java.util.*;

/** Values are parsed as data before code compilation. */
public final class TypedData {
    private TypedData() {}

    public static List<Object> arguments(TestCase c) {
        if (c.signature == null) throw new IllegalArgumentException("Complete signature / complete la firma");
        c.signature.validate();
        Map<String, Object> values = new LinkedHashMap<>();
        for (String part : parts(c.getInput())) {
            int equals = part.indexOf('=');
            if (equals < 1) throw new IllegalArgumentException("parameter = value / parámetro = valor");
            String name = part.substring(0, equals).trim();
            if (!c.signature.names.contains(name) || values.containsKey(name))
                throw new IllegalArgumentException("Parameter / parámetro: " + name);
            try {
                Object value = Json.parse(part.substring(equals + 1));
                validateValue(value, c.signature.types.get(c.signature.names.indexOf(name)));
                values.put(name, value);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException(name + ": " + ex.getMessage(), ex);
            }
        }
        List<Object> ordered = new ArrayList<>();
        for (String name : c.signature.names) {
            if (!values.containsKey(name)) throw new IllegalArgumentException("Missing / falta: " + name);
            ordered.add(values.get(name));
        }
        return ordered;
    }

    private static List<String> parts(String text) {
        List<String> result = new ArrayList<>();
        int start = 0, depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (escaped) { escaped = false; continue; }
            if (quoted && ch == '\\') { escaped = true; continue; }
            if (ch == '"') quoted = !quoted;
            if (quoted) continue;
            if (ch == '[') depth++;
            if (ch == ']') depth--;
            if (ch == ',' && depth == 0) {
                result.add(text.substring(start, i).trim());
                start = i + 1;
            }
        }
        if (!text.trim().isEmpty()) result.add(text.substring(start).trim());
        return result;
    }

    /** Valores «nombre = valor» de una entrada, sin validar. Alimenta el campo de cada parámetro. */
    public static Map<String, String> fieldsOf(String input) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String part : parts(input)) {
            int equals = part.indexOf('=');
            if (equals >= 1) {
                fields.put(part.substring(0, equals).trim(), part.substring(equals + 1).trim());
            }
        }
        return fields;
    }

    /** Entrada «nombre = valor, …» a partir de los campos. Los vacíos se omiten. */
    public static String inputOf(Map<String, String> fields) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            if (!field.getValue().trim().isEmpty()) {
                parts.add(field.getKey() + " = " + field.getValue().trim());
            }
        }
        return String.join(", ", parts);
    }

    public static void validate(TestCase c) {
        arguments(c);
        if (c.hasExpected) validateValue(Json.parse(c.getExpected()), c.signature.resultType());
    }

    public static void validateValue(Object value, String type) {
        if (type.endsWith("[]") || type.equals("ListNode") || type.equals("TreeNode")) {
            if (!(value instanceof List<?>)) throw new IllegalArgumentException(type);
            List<?> items = (List<?>) value;
            String element = type.endsWith("[]") ? type.substring(0, type.length() - 2) : "int";
            for (Object item : items) {
                if (type.equals("TreeNode") && item == null) continue;
                validateValue(item, element);
            }
            if (type.equals("TreeNode")) {
                int available = 1;
                for (Object item : items) {
                    if (available == 0) {
                        if (item != null) throw new IllegalArgumentException("Orphan node / nodo sin padre");
                    } else {
                        available--;
                        if (item != null) available += 2;
                    }
                }
            }
            return;
        }
        boolean valid = type.equals("String") && value instanceof String
                || type.equals("boolean") && value instanceof Boolean
                || type.equals("int") && value instanceof Number
                   && ((Number) value).doubleValue() == ((Number) value).intValue();
        if (!valid) throw new IllegalArgumentException("Expected / esperado: " + type);
    }

    public static boolean equal(Object actual, Object expected, String type) {
        validateValue(actual, type);
        validateValue(expected, type);
        if (type.equals("TreeNode")) {
            actual = trimTree((List<?>) actual);
            expected = trimTree((List<?>) expected);
        }
        return Json.write(actual).equals(Json.write(expected));
    }

    private static List<?> trimTree(List<?> values) {
        int end = values.size();
        while (end > 0 && values.get(end - 1) == null) end--;
        return values.subList(0, end);
    }
}
