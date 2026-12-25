/** Abre Paper en el iPhone: quita la coletilla "-internal" de la versión de Java, que Paper rechaza, y arranca normal. */
public class Arranque {
    public static void main(String[] args) throws Throwable {
        String v = System.getProperty("java.version", "25");
        if (v.contains("-")) System.setProperty("java.version", v.substring(0, v.indexOf('-')));
        System.setProperty("Paper.IgnoreJavaVersion", "true");
        try {
            Class.forName("io.papermc.paperclip.Main").getMethod("main", String[].class).invoke(null, (Object) args);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
