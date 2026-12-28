package codebench.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** Portable signature shared by the editor, test runner and problem files. */
public final class ProblemSignature {
    public final List<String> names = new ArrayList<>();
    public final List<String> types = new ArrayList<>();
    public String returns = "int";
    public int observedArgument = -1;
    public static final List<String> TYPES = Arrays.asList(
            "int", "boolean", "String", "int[]", "boolean[]", "String[]", "ListNode", "TreeNode", "void");

    public void validate() {
        if (names.size() != types.size()) throw new IllegalArgumentException("Parameters / parámetros");
        java.util.Set<String> unique = new java.util.HashSet<>();
        for (int i = 0; i < names.size(); i++) {
            if (!names.get(i).matches("[A-Za-z_][A-Za-z0-9_]*") || !unique.add(names.get(i)))
                throw new IllegalArgumentException("Parameter / parámetro: " + names.get(i));
            if (!TYPES.contains(types.get(i)) || types.get(i).equals("void"))
                throw new IllegalArgumentException("Type / tipo: " + types.get(i));
        }
        if (!TYPES.contains(returns) || observedArgument < -1 || observedArgument >= names.size())
            throw new IllegalArgumentException("Return / retorno");
        if (observedArgument < 0 && returns.equals("void"))
            throw new IllegalArgumentException("Select observed argument / seleccione argumento a comparar");
        if (observedArgument >= 0 && !isMutable(types.get(observedArgument)))
            throw new IllegalArgumentException("Observed must be an array or node / observado debe ser arreglo o nodo: "
                    + names.get(observedArgument));
    }

    /** Solo los arreglos y los nodos pueden cambiar durante la llamada, así que son los únicos comparables. */
    private static boolean isMutable(String type) {
        return type.endsWith("[]") || type.equals("ListNode") || type.equals("TreeNode");
    }

    public String resultType() {
        return observedArgument < 0 ? returns : types.get(observedArgument);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("names", new ArrayList<>(names));
        map.put("types", new ArrayList<>(types));
        map.put("returns", returns);
        map.put("observedArgument", observedArgument);
        return map;
    }

    public static ProblemSignature fromMap(Map<?, ?> map) {
        ProblemSignature signature = new ProblemSignature();
        for (Object name : (List<?>) map.get("names")) signature.names.add((String) name);
        for (Object type : (List<?>) map.get("types")) signature.types.add((String) type);
        signature.returns = (String) map.get("returns");
        signature.observedArgument = ((Number) map.get("observedArgument")).intValue();
        signature.validate();
        return signature;
    }
}
