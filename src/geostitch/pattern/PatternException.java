package geostitch.pattern;

import geostitch.mesh.ModelException;

/** The surface or the stitch size does not lead to a workable pattern. The message is shown to the user. */
public class PatternException extends ModelException {
    public PatternException(String message) {
        super(message);
    }
}
