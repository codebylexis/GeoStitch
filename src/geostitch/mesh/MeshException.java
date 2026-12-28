package geostitch.mesh;

/** The input mesh cannot be read or cannot be parameterized. The message is shown to the user. */
public class MeshException extends RuntimeException {
    public MeshException(String message) {
        super(message);
    }

    public MeshException(String message, Throwable cause) {
        super(message, cause);
    }
}
