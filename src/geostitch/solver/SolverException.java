package geostitch.solver;

import geostitch.mesh.ModelException;

/** The stitch coordinate could not be computed. */
public class SolverException extends ModelException {
    public SolverException(String message) {
        super(message);
    }
}
