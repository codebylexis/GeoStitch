package geostitch.mesh;

/**
 * Something about the model or the settings prevents a result. The message is written for
 * the user; any other exception is a bug and is reported with its stack trace.
 */
public class ModelException extends RuntimeException {
    public ModelException(String message) {
        super(message);
    }

    public ModelException(String message, Throwable cause) {
        super(message, cause);
    }
}
