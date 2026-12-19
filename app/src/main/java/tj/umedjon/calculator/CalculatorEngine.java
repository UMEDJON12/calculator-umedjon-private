package tj.umedjon.calculator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Platform-independent decimal calculator. No eval(), network, or binary floating point. */
public final class CalculatorEngine {
    private static final MathContext MC = new MathContext(16, RoundingMode.HALF_UP);
    private final ArrayList<String> tokens = new ArrayList<>();
    private boolean finished;
    private boolean failed;
    private String lastEquation = "";
    public CalculatorEngine() { clear(); }
    public void clear() { tokens.clear(); tokens.add("0"); finished = false; failed = false; lastEquation = ""; }
    private boolean operator(String s) { return s.equals("+") || s.equals("−") || s.equals("×") || s.equals("÷"); }
    private String last() { return tokens.get(tokens.size()-1); }
    private void replace(String value) { tokens.set(tokens.size()-1, value); }
    private void edit() { if (finished) { finished=false; lastEquation=""; } failed=false; }
    public void digit(char digit) {
        if (digit<'0' || digit>'9') return;
        if (finished || failed) clear();
        String s=last();
        if (operator(s)) { tokens.add(""); s=""; }
        if (s.endsWith("%")) s="";
        if (s.replace("-", "").replace(".", "").length()>=24) throw new IllegalArgumentException("Не более 24 цифр в одном числе");
        if (s.equals("0")) s="";
        if (s.equals("-0")) s="-";
        replace(s+digit);
    }
    public void decimal() {
        if (finished || failed) clear();
        if (operator(last())) tokens.add("0");
        String s=last();
        if (s.endsWith("%")) s="0";
        if (s.indexOf('.')>=0) return;
        if (s.isEmpty() || s.equals("-")) s+="0";
        replace(s+".");
    }
    public void operation(String op) {
        if (!operator(op)) return;
        edit();
        if (tokens.size()>=127) throw new IllegalArgumentException("Вычислите результат перед продолжением");
        if (operator(last())) replace(op);
        else { if (last().equals("-")) replace("0"); tokens.add(op); }
    }
    public void sign() {
        edit();
        if (operator(last())) tokens.add("0");
        String s=last();
        replace(s.startsWith("-")?s.substring(1):"-"+s);
    }
    public void percent() {
        edit();
        if (operator(last())) throw new IllegalArgumentException("Сначала введите число");
        if (!last().endsWith("%")) replace(last()+"%");
    }
    public void delete() {
        edit();
        if (operator(last())) { tokens.remove(tokens.size()-1); return; }
        String s=last();
        s=s.substring(0, Math.max(0,s.length()-1));
        if (s.isEmpty() || s.equals("-")) {
            if (tokens.size()>1) tokens.remove(tokens.size()-1); else replace("0");
        } else replace(s);
    }
    public String expression() {
        if (finished) return lastEquation;
        StringBuilder b=new StringBuilder();
        for (String s:tokens) { if (b.length()>0) b.append(' '); b.append(s.replace('.',',')); }
        return b.toString();
    }
    public String display() {
        if (failed) return "Ошибка";
        String s=last();
        if (operator(s)) s=tokens.get(tokens.size()-2);
        return s.replace('.',',');
    }
    public String rawDisplay() { return display().replace(',','.'); }
    public boolean isFinished() { return finished; }
    /** Calculates without changing tokens, history, finished or error state. */
    public String preview() {
        if(failed || operator(last())) return null;
        try {
            Parser parser=new Parser(tokens);
            BigDecimal value=parser.sum();
            return parser.index==tokens.size()?format(value):null;
        } catch(IllegalArgumentException | ArithmeticException error) { return null; }
    }
    public String calculate() {
        if (operator(last())) throw new IllegalArgumentException("Завершите выражение: введите число");
        boolean wasFinished=finished;
        String equation=finished ? last() : expression();
        try {
            Parser p=new Parser(tokens);
            BigDecimal n=p.sum();
            if (p.index!=tokens.size()) throw new IllegalArgumentException("Проверьте выражение");
            String value=format(n);
            tokens.clear(); tokens.add(value); finished=true; failed=false;
            if (!wasFinished || lastEquation.isEmpty()) lastEquation=equation+" =";
            return value;
        } catch (ArithmeticException e) {
            failed=true;
            throw new IllegalArgumentException("Невозможно разделить на ноль");
        }
    }
    private static String format(BigDecimal n) {
        n=n.round(MC).stripTrailingZeros();
        if (n.signum()==0) return "0";
        if (n.precision()-n.scale()>100 || n.scale()>100) throw new IllegalArgumentException("Результат вне допустимого диапазона");
        return n.toPlainString();
    }
    public void useResult(String result) {
        BigDecimal n;
        try { n=new BigDecimal(result); } catch (RuntimeException e) { throw new IllegalArgumentException("Неверное число"); }
        String s=format(n); clear(); replace(s); finished=true;
    }
    public String save() { StringBuilder b=new StringBuilder((finished?"1":"0")+";"+lastEquation+";"); for(int i=0;i<tokens.size();i++){if(i>0)b.append('|');b.append(tokens.get(i));} return b.toString(); }
    public void restore(String state) {
        clear();
        if (state==null || state.length()>5000) return;
        try {
            String[] parts=state.split(";",-1);
            if (parts.length!=3 || !(parts[0].equals("0") || parts[0].equals("1"))) return;
            List<String> list=Arrays.asList(parts[2].split("\\|",-1));
            if (list.isEmpty() || list.size()>127) return;
            for (int i=0;i<list.size();i++) {
                String s=list.get(i);
                if ((i%2==1 && !operator(s)) || (i%2==0 && !s.matches("-?[0-9]{1,101}(\\.[0-9]{0,101})?%?"))) return;
            }
            tokens.clear(); tokens.addAll(list); finished=parts[0].equals("1"); lastEquation=parts[1];
        } catch (RuntimeException e) { clear(); }
    }
    private static final class Value {
        BigDecimal number; boolean relative;
        Value(BigDecimal n,boolean r) { number=n; relative=r; }
    }
    private static final class Parser {
        final List<String> input; int index;
        Parser(List<String> input) { this.input=input; }
        Value factor() {
            if (index>=input.size()) throw new IllegalArgumentException("Введите число");
            String s=input.get(index++); boolean percent=s.endsWith("%");
            if (percent) s=s.substring(0,s.length()-1);
            BigDecimal n;
            try { n=new BigDecimal(s); } catch (NumberFormatException e) { throw new IllegalArgumentException("Проверьте число"); }
            return new Value(percent?n.divide(new BigDecimal("100"),MC):n,percent);
        }
        Value term() {
            Value n=factor();
            while(index<input.size() && (input.get(index).equals("×") || input.get(index).equals("÷"))) {
                String op=input.get(index++); BigDecimal r=factor().number;
                n.number=op.equals("×")?n.number.multiply(r,MC):n.number.divide(r,MC); n.relative=false;
            }
            return n;
        }
        BigDecimal sum() {
            BigDecimal n=term().number;
            while(index<input.size()) {
                String op=input.get(index++);
                if (!op.equals("+") && !op.equals("−")) throw new IllegalArgumentException("Проверьте действие");
                Value r=term(); BigDecimal v=r.relative?n.multiply(r.number,MC):r.number;
                n=op.equals("+")?n.add(v,MC):n.subtract(v,MC);
            }
            return n;
        }
    }
}
