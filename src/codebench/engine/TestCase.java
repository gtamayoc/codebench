package codebench.engine;

/**
 * Caso de prueba: llama al método de la solución con una entrada y compara con el valor esperado.
 * La entrada es la lista de argumentos en Java, por ejemplo {@code new int[]{3, 5, 7, 9}}.
 */
public final class TestCase {

    private String name;
    private String input;
    private String expected;
    public String id = java.util.UUID.randomUUID().toString();
    public boolean example;
    public boolean data;
    public boolean hasExpected = true;
    public String language = "JAVA";
    public String provenance = "";
    public ProblemSignature signature;

    public TestCase(String name, String input, String expected) {
        this.name = name;
        this.input = input;
        this.expected = expected;
    }

    public TestCase copy() {
        TestCase copy = new TestCase(name, input, expected);
        copy.id = id;
        copy.example = example;
        copy.data = data;
        copy.hasExpected = hasExpected;
        copy.language = language;
        copy.provenance = provenance;
        copy.signature = signature == null ? null : ProblemSignature.fromMap(signature.toMap());
        return copy;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getInput() {
        return input;
    }

    public void setInput(String input) {
        this.input = input;
    }

    public String getExpected() {
        return expected;
    }

    public void setExpected(String expected) {
        this.expected = expected;
    }
}
