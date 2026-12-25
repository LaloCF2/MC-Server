import java.util.*;
/** Escribe el resultado exacto (en bits) de cada operación, para comparar el Java de 32 bits con uno sano. */
public class Mate {
    interface D2 { Object f(double a, double b); }
    static final Map<String, D2> OPS = new LinkedHashMap<>();
    static String h(Object o) { return o instanceof Double d ? Long.toHexString(Double.doubleToRawLongBits(d)) + " " + d : o instanceof Float f ? Integer.toHexString(Float.floatToRawIntBits(f)) + " " + f : String.valueOf(o); }
    static void op(String n, D2 f) { OPS.put(n, f); }
    static double suma(double a, double b) { return a + b; }
    static float sumaf(float a, float b) { return a + b; }
    static double mezcla(int i, double a, long l, float f, double b) { return i + a + l + f + b; }
    static int[] arr = {0, 0, 0};
    public static void main(String[] x) {
        op("suma", (a, b) -> a + b); op("resta", (a, b) -> a - b); op("mult", (a, b) -> a * b); op("div", (a, b) -> a / b); op("neg", (a, b) -> -a);
        op("rem", (a, b) -> a % b); op("remf", (a, b) -> (float) a % (float) b);
        op("sumaf", (a, b) -> (float) a + (float) b); op("multf", (a, b) -> (float) a * (float) b); op("divf", (a, b) -> (float) a / (float) b);
        op("llamada", (a, b) -> suma(a, b)); op("llamadaf", (a, b) -> sumaf((float) a, (float) b)); op("mezcla", (a, b) -> mezcla(3, a, 5L, (float) b, b));
        op("d2i", (a, b) -> (int) a); op("d2l", (a, b) -> (long) a); op("d2f", (a, b) -> (float) a); op("f2d", (a, b) -> (double) (float) a); op("f2i", (a, b) -> (int) (float) a); op("f2l", (a, b) -> (long) (float) a);
        op("i2d", (a, b) -> (double) (int) a); op("l2d", (a, b) -> (double) ((long) a * 100000000007L)); op("i2f", (a, b) -> (float) (int) a); op("l2f", (a, b) -> (float) ((long) a * 100000000007L));
        op("bits", (a, b) -> Double.doubleToRawLongBits(a)); op("bits2", (a, b) -> Double.longBitsToDouble(Double.doubleToRawLongBits(a) + 1)); op("bitsf", (a, b) -> Float.floatToRawIntBits((float) a));
        op("menor", (a, b) -> a < b); op("mayorIgual", (a, b) -> a >= b); op("lmul", (a, b) -> (long) (a * 1e6) * (long) (b * 1e6)); op("ldiv", (a, b) -> (long) (a * 1e12) / 1234567L); op("lrem", (a, b) -> (long) (a * 1e12) % 1234567L);
        op("lshl", (a, b) -> (Double.doubleToRawLongBits(a) << ((int) Math.abs(b) & 63))); op("lshr", (a, b) -> (Double.doubleToRawLongBits(a) >> 32)); op("lushr", (a, b) -> (Double.doubleToRawLongBits(a) >>> 52));
        op("idiv", (a, b) -> (int) (a * 1000) / 7); op("irem", (a, b) -> (int) (a * 1000) % 7);
        op("abs", (a, b) -> Math.abs(a)); op("absf", (a, b) -> Math.abs((float) a)); op("min", (a, b) -> Math.min(a, b)); op("max", (a, b) -> Math.max(a, b)); op("floor", (a, b) -> Math.floor(a)); op("ceil", (a, b) -> Math.ceil(a)); op("rint", (a, b) -> Math.rint(a));
        op("round", (a, b) -> Math.round(a)); op("sqrt", (a, b) -> Math.sqrt(Math.abs(a))); op("sqrtE", (a, b) -> StrictMath.sqrt(Math.abs(a))); op("sqrtf", (a, b) -> (float) Math.sqrt((float) Math.abs(a)));
        op("fma", (a, b) -> Math.fma(a, b, 1.5)); op("fmaf", (a, b) -> Math.fma((float) a, (float) b, 1.5f)); op("scalb", (a, b) -> Math.scalb(a, 5)); op("exponente", (a, b) -> Math.getExponent(a)); op("multAlta", (a, b) -> Math.multiplyHigh(Double.doubleToRawLongBits(a), 0x123456789ABCDEFL));
        op("hash", (a, b) -> Double.hashCode(a)); op("texto", (a, b) -> Double.parseDouble(Double.toString(a)));
        op("Ssin", (a, b) -> StrictMath.sin(a)); op("Scos", (a, b) -> StrictMath.cos(a)); op("Slog", (a, b) -> StrictMath.log(Math.abs(a))); op("Sexp", (a, b) -> StrictMath.exp(a)); op("Spow", (a, b) -> StrictMath.pow(Math.abs(a), b));
        op("Msin", (a, b) -> (float) Math.sin(a)); op("Mcos", (a, b) -> (float) Math.cos(a)); op("Mtan", (a, b) -> (float) Math.tan(a)); op("Mlog", (a, b) -> (float) Math.log(Math.abs(a))); op("Mlog10", (a, b) -> (float) Math.log10(Math.abs(a))); op("Mexp", (a, b) -> (float) Math.exp(a)); op("Mpow", (a, b) -> (float) Math.pow(Math.abs(a), b)); op("Mcbrt", (a, b) -> (float) Math.cbrt(a)); op("Matan2", (a, b) -> (float) Math.atan2(a, b));
        double[] v = {1, 2, 0.5, -1, 3.7, -2.25, 10, 0.1, 7, -7.5, 100.25, 1e-3};
        int n = Integer.getInteger("rondas", 1);
        for (var e : OPS.entrySet()) {
            for (int i = 0; i < n; i++) for (double a : v) try { e.getValue().f(a, 3.0); } catch (Throwable t) { }
            for (double a : v) for (double b : new double[]{3, -0.75}) {
                String r; try { r = h(e.getValue().f(a, b)); } catch (Throwable t) { r = "FALLA " + t + " " + (t.getStackTrace().length > 0 ? t.getStackTrace()[0] : ""); }
                System.out.println(e.getKey() + " (" + a + "," + b + ") = " + r);
            }
        }
    }
}
