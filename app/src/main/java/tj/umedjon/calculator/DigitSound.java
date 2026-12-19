package tj.umedjon.calculator;

/**
 * Choice of the sound played when a digit 0-9 is entered. Kept free of Android
 * resources so the selection rules are unit-tested: index 0 is the original
 * calculator click (the default, never removed), 1..4 are the drop recordings.
 */
public final class DigitSound {
    /** The original click shipped with the calculator. */
    public static final int STANDARD = 0;
    /** Five variants: the standard click plus four drop samples. */
    public static final int COUNT = 5;
    private static final String[] NAMES = {"Стандартный", "Капля 1", "Капля 2", "Капля 3", "Капля 4"};

    private DigitSound() {}

    /** A stored value outside the known range falls back to the standard click. */
    public static int normalize(int stored) {
        return stored >= 0 && stored < COUNT ? stored : STANDARD;
    }

    public static boolean isDrop(int index) {
        return normalize(index) > STANDARD;
    }

    /** Drop sample number 1..4 for a drop choice, 0 for the standard click. */
    public static int dropNumber(int index) {
        return isDrop(index) ? normalize(index) : 0;
    }

    public static String name(int index) {
        return NAMES[normalize(index)];
    }
}
