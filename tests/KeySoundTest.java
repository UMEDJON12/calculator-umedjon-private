package tj.umedjon.calculator;

public final class KeySoundTest {
    private static int count;
    static void same(KeySound.Kind expected,String key) {
        count++;
        KeySound.Kind actual=KeySound.forKey(key);
        if(actual!=expected)throw new AssertionError("key="+key+", expected="+expected+", actual="+actual);
    }
    public static void main(String[] args){
        same(KeySound.Kind.DIGIT,"0");same(KeySound.Kind.DIGIT,"7");same(KeySound.Kind.DIGIT,"9");
        same(KeySound.Kind.COMMA,",");same(KeySound.Kind.COMMA,"decimal");
        same(KeySound.Kind.PLUS,"+");same(KeySound.Kind.MINUS,"−");same(KeySound.Kind.MINUS,"-");
        same(KeySound.Kind.MULTIPLY,"×");same(KeySound.Kind.MULTIPLY,"*");same(KeySound.Kind.DIVIDE,"÷");same(KeySound.Kind.DIVIDE,"/");
        same(KeySound.Kind.EQUALS,"equals");same(KeySound.Kind.PERCENT,"percent");same(KeySound.Kind.SIGN,"sign");
        same(KeySound.Kind.DELETE,"delete");same(KeySound.Kind.CLEAR,"clear");
        same(KeySound.Kind.DIGIT,null);same(KeySound.Kind.DIGIT,"unknown");
        count++;if(KeySound.Kind.CLEAR==KeySound.forKey("delete"))throw new AssertionError("clear and delete share a sound");
        count++;if(KeySound.Kind.PLUS==KeySound.forKey("−"))throw new AssertionError("plus and minus share a sound");
        count++;if(KeySound.Kind.MULTIPLY==KeySound.forKey("÷"))throw new AssertionError("multiply and divide share a sound");
        System.out.println("PASS: "+count+" key sound checks");
    }
}
