package geostitch.pattern;

/** The surface cannot be worked from the chosen starting point, but another one may do. */
public class UnsuitableStartException extends PatternException {
    public UnsuitableStartException(String message) {
        super(message);
    }
}
