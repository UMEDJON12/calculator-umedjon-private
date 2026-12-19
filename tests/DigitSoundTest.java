package tj.umedjon.calculator;

public final class DigitSoundTest {
    private static int count;
    private static void same(int expected,int actual,String what) {
        count++;
        if (expected != actual) throw new AssertionError(what + ": expected " + expected + ", got " + actual);
    }
    private static void text(String expected,String actual,String what) {
        count++;
        if (!expected.equals(actual)) throw new AssertionError(what + ": expected " + expected + ", got " + actual);
    }
    private static void yes(boolean value,String what) {
        count++;
        if (!value) throw new AssertionError(what);
    }
    public static void main(String[] args) {
        // The default stays the original click after an update or a missing value.
        same(0,DigitSound.normalize(0),"default stays standard");
        same(4,DigitSound.normalize(4),"fourth drop");
        same(0,DigitSound.normalize(-1),"negative stored value falls back");
        same(0,DigitSound.normalize(DigitSound.COUNT),"unknown stored value falls back");
        same(0,DigitSound.normalize(99),"out-of-range stored value falls back");
        same(5,DigitSound.COUNT,"exactly five variants");
        yes(!DigitSound.isDrop(0),"standard is not a drop");
        for (int i = 1; i < DigitSound.COUNT; i++) yes(DigitSound.isDrop(i), "choice " + i + " is a drop");
        same(1,DigitSound.dropNumber(1),"drop number 1");
        same(4,DigitSound.dropNumber(4),"drop number 4");
        same(0,DigitSound.dropNumber(0),"standard has no drop number");
        text("Стандартный",DigitSound.name(0),"standard name");
        text("Капля 1",DigitSound.name(1),"first drop name");
        text("Капля 4",DigitSound.name(4),"fourth drop name");
        yes(DigitSound.isDrop(DigitSound.normalize(3)),"normalized drop stays a drop");
        String[] names = new String[DigitSound.COUNT];
        for (int i = 0; i < DigitSound.COUNT; i++) {
            names[i] = DigitSound.name(i);
            yes(names[i] != null && !names[i].isEmpty(), "name " + i + " is readable");
        }
        for (int i = 0; i < DigitSound.COUNT; i++)
            for (int j = i + 1; j < DigitSound.COUNT; j++)
                yes(!names[i].equals(names[j]), "names differ at " + i + "/" + j);
        System.out.println("PASS: " + count + " digit sound checks");
    }
}
