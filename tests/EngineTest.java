package tj.umedjon.calculator;

public final class EngineTest {
    private static int count;
    static void same(String expected,String actual) {count++;if(!expected.equals(actual))throw new AssertionError("expected="+expected+", actual="+actual);}
    static CalculatorEngine input(String s){CalculatorEngine e=new CalculatorEngine();type(e,s);return e;}
    static void type(CalculatorEngine e,String s){for(char c:s.toCharArray()){
        if(c>='0'&&c<='9')e.digit(c);else if(c=='.')e.decimal();else if(c=='%')e.percent();
        else if(c=='~')e.sign();else if(c=='<')e.delete();else if(c=='=')e.calculate();
        else if(c=='+')e.operation("+");else if(c=='-')e.operation("−");else if(c=='*')e.operation("×");else if(c=='/')e.operation("÷");else throw new AssertionError("unknown key");
    }}
    static void result(String expr,String expected){same(expected,input(expr).calculate());}
    public static void main(String[] args){
        result("2+3","5");result("2+3*4","14");result("20/5+2*3-1","9");result("18/3/2","3");
        result("0.1+0.2","0.3");result("1.005*100","100.5");result("00012+0003","15");
        result("200+10%","220");result("200-10%","180");result("200*10%","20");result("200/10%","2000");result("10%","0.1");
        result("200+10%+10%","242");result("200+10%*2","200.2");result("100+20*3+10%","176");
        result("5~-2~","-3");result("5-2~","7");result("5*2~","-10");result("0~","0");
        result("1/3","0.3333333333333333");result("2/3","0.6666666666666667");result("1/8","0.125");
        result("12<3","13");result("12+<*3","36");result("12+3<4","16");result("5%<","5");
        result("5+-2","3");result("5.+.2","5.2");result("5~.2","-5.2");result("1..2","1.2");
        CalculatorEngine e=input("1+2");same("3",e.calculate());same("1 + 2 =",e.expression());same("3",e.calculate());same("1 + 2 =",e.expression());
        type(e,"4");same("4",e.display());type(e,"+6");same("10",e.calculate());type(e,"*2");same("20",e.calculate());
        e=input("42");e.sign();same("-42",e.rawDisplay());e.sign();same("42",e.display());
        e=input("1+2*3");String state=e.save();CalculatorEngine restored=new CalculatorEngine();restored.restore(state);same("7",restored.calculate());
        state=restored.save();restored.clear();restored.restore(state);same("7",restored.display());same("1 + 2 × 3 =",restored.expression());
        e=input("12+");restored.restore(e.save());same("12 +",restored.expression());type(restored,"3");same("15",restored.calculate());
        restored.restore("bad");same("0",restored.display());restored.restore("0;;bad|+");same("0",restored.display());
        restored.restore("0;;1|nonsense|2");same("0",restored.display());
        e=input("4/0");try{e.calculate();throw new AssertionError("division by zero accepted");}catch(IllegalArgumentException ex){same("Невозможно разделить на ноль",ex.getMessage());}type(e,"7");same("7",e.calculate());
        e=input("4+");try{e.calculate();throw new AssertionError("incomplete input accepted");}catch(IllegalArgumentException ex){same("Завершите выражение: введите число",ex.getMessage());}
        e.useResult("12.5");type(e,"+2");same("14.5",e.calculate());
        e.useResult("25");same("25",e.calculate());same("25 =",e.expression());
        e=input("123456789012345678901234");try{e.digit('5');throw new AssertionError("length limit failed");}catch(IllegalArgumentException ex){count++;}
        e.clear();same("0",e.display());e.delete();same("0",e.display());
        result("0-0.2","-0.2");result("10~%+5","4.9");result("10+5~%","9.5");
        for(int i=0;i<30;i++){result(i+"+"+(i+1),Integer.toString(i+i+1));result(i+"*"+i,Integer.toString(i*i));}
        e=input("8+8");state=e.save();same("16",e.preview());same(state,e.save());same("16",e.calculate());
        same("16",e.preview());
        e=input("2+3*4");same("14",e.preview());
        e=input("200+10%");same("220",e.preview());
        e=input("8+");state=e.save();same("null",String.valueOf(e.preview()));same(state,e.save());
        e=input("8/0");state=e.save();same("null",String.valueOf(e.preview()));same(state,e.save());
        e.delete();e.digit('2');same("4",e.preview());same("4",e.calculate());
        e=input("0.1+0.2");same("0.3",e.preview());same("0.3",e.calculate());
        System.out.println("PASS: "+count+" checks");
    }
}
