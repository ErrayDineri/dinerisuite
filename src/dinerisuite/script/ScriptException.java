package dinerisuite.script;

/** A script that does not compile, failed while it ran, or ran for too long. The message is meant for its author. */
public final class ScriptException extends Exception {
    private static final long serialVersionUID = 1L;

    public ScriptException(String message) { super(message); }

    public ScriptException(String message, Throwable cause) { super(message, cause); }
}
