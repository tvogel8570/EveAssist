package archfixture.clean.logging;

/** The one class that may use the MDC, and the one in a module's base package that is neither a record nor a bean. */
public final class LogContext {

    private LogContext() {
    }

    public static void label(String value) {
        org.slf4j.MDC.put("label", value);
    }
}
