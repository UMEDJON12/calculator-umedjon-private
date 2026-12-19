package tj.umedjon.calculator;

public final class VoiceExpressionTest {
    static int checks;
    static void check(boolean ok,String description){checks++;if(!ok)throw new AssertionError(description);}
    static void phrase(String text,String expression,String result,boolean equals){
        VoiceExpression.Parsed parsed=VoiceExpression.parse(text);CalculatorEngine e=new CalculatorEngine();e.restore(parsed.state);
        check(e.expression().equals(expression),text+" -> "+e.expression());
        check(parsed.equals==equals,"Equals flag: "+text);
        check(result==null?e.preview()==null:result.equals(e.preview()),"Preview: "+text+" -> "+e.preview());
        if(equals&&result!=null)check(result.equals(e.calculate()),"Final: "+text);
    }
    static void reject(String text){try{VoiceExpression.parse(text);throw new AssertionError("Accepted: "+text);}catch(IllegalArgumentException expected){checks++;}}
    public static void main(String[] args){
        phrase("2 + 2","2 + 2","4",false);
        phrase("два плюс два равно","2 + 2","4",true);
        phrase("2 2 + 2 =","22 + 2","24",true);
        phrase("два два плюс два равно","22 + 2","24",true);
        phrase("Двадцать два плюс два равно.","22 + 2","24",true);
        phrase("сто двадцать три умножить на четыре","123 × 4","492",false);
        phrase("2 x 2","2 × 2","4",false);
        phrase("2 x 2 =","2 × 2","4",true);
        phrase("два х два равно","2 × 2","4",true);
        phrase("2х2","2 × 2","4",false);
        phrase("два икс два","2 × 2","4",false);
        phrase("два на два равно","2 × 2","4",true);
        phrase("две тысячи пятьсот разделить на пять равно","2500 ÷ 5","500",true);
        phrase("один миллион двести тысяч три плюс один","1200003 + 1","1200004",false);
        phrase("минус два плюс три","-2 + 3","1",false);
        phrase("два умножить на минус три равно","2 × -3","-6",true);
        phrase("два минус минус три","2 − -3","5",false);
        phrase("ноль запятая ноль пять плюс 0,15 равно","0,05 + 0,15","0.2",true);
        phrase("две целых двадцать пять плюс 0.75","2,25 + 0,75","3",false);
        phrase("200 плюс 10 процентов равно","200 + 10%","220",true);
        phrase("двадцать процентов","20%","0.2",false);
        phrase("8 / 0 =","8 ÷ 0",null,true);
        phrase("2+3*4","2 + 3 × 4","14",false);
        for(String text:new String[]{"","привет","2 +","2 + равно","равно","2 равно 3","2 + + 3","два кота плюс два","одиннадцать два","двадцать тридцать","сто сто","тысяча миллион","2,3,4","2 % %","2 % 3","2e3 + 1","2;clear()","9999999999999999999999999 + 1"})reject(text);
        CalculatorEngine original=new CalculatorEngine();original.digit('8');String state=original.save();
        try{VoiceExpression.parse("два кота плюс два");}catch(IllegalArgumentException expected){}
        check(state.equals(original.save()),"Rejected phrase changed live calculator");
        System.out.println("PASS: "+checks+" voice parser checks");
    }
}
