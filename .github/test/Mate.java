import java.util.*;
import java.util.function.*;
/** Compara las operaciones rápidas de Java (Math, que usa atajos del procesador) con las exactas (StrictMath). */
public class Mate {
    static Map<String, String> bad = new TreeMap<>();
    static void eq(String n, double got, double want, Object in) {
        if (Double.compare(got, want) != 0 && !(Math.abs(got - want) <= Math.ulp(want) * 2)) bad.putIfAbsent(n, in + " dio " + got + " y debía ser " + want);
    }
    static double nan0(double a) { return a != a ? 1 : 0; }
    static void ronda(double[] v) {
        for (double a : v) {
            eq("sin", Math.sin(a), StrictMath.sin(a), a); eq("cos", Math.cos(a), StrictMath.cos(a), a); eq("tan", Math.tan(a), StrictMath.tan(a), a);
            eq("log", Math.log(a), StrictMath.log(a), a); eq("log10", Math.log10(a), StrictMath.log10(a), a); eq("exp", Math.exp(a), StrictMath.exp(a), a);
            eq("sqrt", Math.sqrt(a), StrictMath.sqrt(a), a); eq("cbrt", Math.cbrt(a), StrictMath.cbrt(a), a); eq("floor", Math.floor(a), StrictMath.floor(a), a);
            eq("ceil", Math.ceil(a), StrictMath.ceil(a), a); eq("rint", Math.rint(a), StrictMath.rint(a), a); eq("abs", Math.abs(a), a < 0 ? -a : a == 0 ? 0.0 : a, a);
            eq("d2f", (float) a, Float.parseFloat(Double.toString(a)), a); eq("round", Math.round(a), new java.math.BigDecimal(a).add(new java.math.BigDecimal("0.5")).setScale(0, java.math.RoundingMode.FLOOR).longValue(), a);
            eq("d2l", (long) a, new java.math.BigDecimal(a).longValue(), a); eq("bits", Double.longBitsToDouble(Double.doubleToRawLongBits(a)), a, a);
            eq("neg", -a, 0.0 - a == 0 ? -a : 0.0 - a, a); eq("tanh", Math.tanh(a), StrictMath.tanh(a), a);
            for (double b : v) {
                eq("pow", Math.pow(a, b), StrictMath.pow(a, b), a + "^" + b); eq("min", Math.min(a, b), a < b ? a : b, a + "," + b); eq("max", Math.max(a, b), a > b ? a : b, a + "," + b);
                eq("fma", Math.fma(a, b, a), new java.math.BigDecimal(a).multiply(new java.math.BigDecimal(b)).add(new java.math.BigDecimal(a)).doubleValue(), a + "," + b);
                eq("rem", a % b, b == 0 ? Double.NaN : StrictMath.IEEEremainder(a, b) == a % b ? a % b : a - b * (long) (a / b), a + "%" + b); eq("atan2", Math.atan2(a, b), StrictMath.atan2(a, b), a + "," + b);
                eq("fmaf", Math.fma((float) a, (float) b, 1f), new java.math.BigDecimal((float) a).multiply(new java.math.BigDecimal((float) b)).add(java.math.BigDecimal.ONE).floatValue(), a + "," + b);
                eq("signum", Math.signum(a), a > 0 ? 1 : a < 0 ? -1 : a, a); eq("copySign", Math.copySign(a, b), Double.longBitsToDouble((Double.doubleToRawLongBits(a) & Long.MAX_VALUE) | (Double.doubleToRawLongBits(b) & Long.MIN_VALUE)), a + "," + b);
            }
        }
    }
    public static void main(String[] x) {
        double[] v = {1, 2, 0.5, -1, 3.7, -2.25, 10, 0.1, 7, -7.5, 100.25, 1e-3, 4, 9};
        int n = Integer.getInteger("rondas", 1);
        for (int i = 0; i < n; i++) ronda(v);
        System.out.println(System.getProperty("nombre") + " rondas=" + n + " → " + (bad.isEmpty() ? "TODO BIEN" : bad.toString()));
    }
}
