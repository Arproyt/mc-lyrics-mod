package dev.voxle.core.util;

/** Minimal logging facade so the core never depends on a particular Minecraft logging library. */
public final class Log {
    public interface Sink { void log(boolean error, String message, Throwable cause); }

    private static volatile Sink sink = new Sink() {
        @Override public void log(boolean error, String message, Throwable cause) {
            (error ? System.err : System.out).println("[Voxle] " + message);
            if (cause != null) cause.printStackTrace();
        }
    };

    private Log() {}

    public static void setSink(Sink s) { sink = s; }
    public static void info(String message) { sink.log(false, message, null); }
    public static void warn(String message, Throwable cause) { sink.log(true, message, cause); }
}
