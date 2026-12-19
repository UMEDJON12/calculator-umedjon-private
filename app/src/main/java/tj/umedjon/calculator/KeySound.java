package tj.umedjon.calculator;

/** Maps calculator keys to feedback earcons. Pure Java so the mapping is unit-tested. */
public final class KeySound {
    public enum Kind { DIGIT, COMMA, PLUS, MINUS, MULTIPLY, DIVIDE, EQUALS, PERCENT, SIGN, DELETE, CLEAR }

    private KeySound() {}

    public static Kind forKey(String key) {
        if (key == null) return Kind.DIGIT;
        switch (key) {
            case ",": case "decimal": return Kind.COMMA;
            case "+": return Kind.PLUS;
            case "−": case "-": return Kind.MINUS;
            case "×": case "*": return Kind.MULTIPLY;
            case "÷": case "/": return Kind.DIVIDE;
            case "equals": return Kind.EQUALS;
            case "percent": return Kind.PERCENT;
            case "sign": return Kind.SIGN;
            case "delete": return Kind.DELETE;
            case "clear": return Kind.CLEAR;
            default: return Kind.DIGIT;
        }
    }
}
