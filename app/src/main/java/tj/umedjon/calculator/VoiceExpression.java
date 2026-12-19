package tj.umedjon.calculator;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Strict speech-to-expression grammar. Nothing is applied until the whole phrase is valid. */
public final class VoiceExpression {
    public static final class Parsed {
        public final String state;
        public final boolean equals;
        private Parsed(String state,boolean equals){this.state=state;this.equals=equals;}
    }
    private static final Map<String,Integer> NUMBERS=new HashMap<>();
    static {
        String[] words={"ноль","один","два","три","четыре","пять","шесть","семь","восемь","девять","десять","одиннадцать","двенадцать","тринадцать","четырнадцать","пятнадцать","шестнадцать","семнадцать","восемнадцать","девятнадцать"};
        for(int i=0;i<words.length;i++)NUMBERS.put(words[i],i);
        words=new String[]{"двадцать","тридцать","сорок","пятьдесят","шестьдесят","семьдесят","восемьдесят","девяносто"};
        for(int i=0;i<words.length;i++)NUMBERS.put(words[i],20+i*10);
        words=new String[]{"сто","двести","триста","четыреста","пятьсот","шестьсот","семьсот","восемьсот","девятьсот"};
        for(int i=0;i<words.length;i++)NUMBERS.put(words[i],100+i*100);
        NUMBERS.put("нуль",0);NUMBERS.put("одна",1);NUMBERS.put("одно",1);NUMBERS.put("две",2);
    }
    private VoiceExpression(){}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Скажите число, действие и второе число, например «двадцать два плюс два равно».");}
    private static String word(String pattern){return "(?<![\\p{L}\\p{N}_])(?:"+pattern+")(?![\\p{L}\\p{N}_])";}
    public static Parsed parse(String phrase) {
        if(phrase==null||phrase.length()>1000)throw invalid();
        String s=phrase.toLowerCase(Locale.ROOT).replace('ё','е').trim();
        s=s.replaceAll("[.!?]+$","")
            .replaceAll("умножить\\s+на|умноженное\\s+на|помножить\\s+на"," × ")
            .replaceAll("разделить\\s+на|делить\\s+на|деленное\\s+на"," ÷ ")
            .replaceAll(word("плюс")," + ").replaceAll(word("минус")," − ")
            .replaceAll(word("умножить")," × ").replaceAll(word("разделить")," ÷ ")
            // Speech services commonly return the multiplication sign as a letter:
            // «2 x 2» (Latin x), «2 х 2» (Cyrillic х), «2 икс 2», or «два на два».
            .replaceAll("(?<=[0-9])[xXхХ](?=[0-9])"," × ")
            .replaceAll(word("x|х|икс")," × ")
            .replaceAll(word("на")," × ")
            .replaceAll(word("равняется|равно")," = ")
            .replaceAll(word("процент(?:а|ов)?")," % ")
            .replaceAll(word("запятая|точка|цел(?:ая|ых|ое)"),",")
            .replace('*','×').replace('/','÷').replace('-','−');
        s=s.replaceAll("([+−×÷%=,.])"," $1 ").trim();
        if(s.isEmpty())throw invalid();
        String[] tokens=s.split("\\s+");
        CalculatorEngine target=new CalculatorEngine();boolean expectNumber=true,negative=false,equals=false;
        int i=0;
        while(i<tokens.length) {
            if(expectNumber) {
                negative=tokens[i].equals("−");if(negative)i++;
                ArrayList<String> integer=new ArrayList<>(),fraction=new ArrayList<>();boolean decimal=false,percent=false;
                while(i<tokens.length) {
                    String t=tokens[i];
                    if(t.equals("+")||t.equals("−")||t.equals("×")||t.equals("÷")||t.equals("="))break;
                    if(t.equals("%")){if(percent)throw invalid();percent=true;i++;break;}
                    if(t.equals(",")||t.equals(".")){if(decimal)throw invalid();decimal=true;}
                    else (decimal?fraction:integer).add(t);
                    i++;
                }
                if(integer.isEmpty()||decimal&&fraction.isEmpty())throw invalid();
                String number=number(integer);
                if(decimal)number+="."+number(fraction);
                if(number.replace(".","").length()>24)throw new IllegalArgumentException("Не более 24 цифр в одном числе.");
                for(char c:number.toCharArray()){if(c=='.')target.decimal();else target.digit(c);}
                if(negative)target.sign();if(percent)target.percent();expectNumber=false;
            } else {
                String t=tokens[i++];
                if(t.equals("=")){if(i!=tokens.length)throw invalid();equals=true;break;}
                if(!t.equals("+")&&!t.equals("−")&&!t.equals("×")&&!t.equals("÷"))throw invalid();
                target.operation(t);expectNumber=true;
            }
        }
        if(expectNumber)throw invalid();
        return new Parsed(target.save(),equals);
    }
    private static String number(ArrayList<String> words) {
        // Spoken individual digits remain a sequence: «два два», «ноль пять».
        StringBuilder digits=new StringBuilder();boolean dictation=true;
        for(String word:words){Integer n=NUMBERS.get(word);if(word.matches("[0-9]+"))digits.append(word);else if(n!=null&&n<10)digits.append(n);else{dictation=false;break;}}
        if(dictation)return digits.toString();
        BigInteger total=BigInteger.ZERO;int group=0,previousRank=4;long previousScale=Long.MAX_VALUE;
        for(String word:words) {
            long scale=scale(word);
            if(scale>0){
                if(scale>=previousScale)throw invalid();
                total=total.add(BigInteger.valueOf(group==0?1:group).multiply(BigInteger.valueOf(scale)));
                previousScale=scale;group=0;previousRank=4;continue;
            }
            Integer n=NUMBERS.get(word);
            if(n==null||n==0)throw invalid();
            int rank=n>=100?3:n>=20?2:1;
            if(rank>=previousRank)throw invalid();
            group+=n;previousRank=rank;
        }
        return total.add(BigInteger.valueOf(group)).toString();
    }
    private static long scale(String s) {
        if(s.equals("тысяча")||s.equals("тысячи")||s.equals("тысяч"))return 1000;
        if(s.equals("миллион")||s.equals("миллиона")||s.equals("миллионов"))return 1000000;
        if(s.equals("миллиард")||s.equals("миллиарда")||s.equals("миллиардов"))return 1000000000;
        return 0;
    }
}
