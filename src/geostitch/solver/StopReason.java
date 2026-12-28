package geostitch.solver;

/** Why a solver stopped. Only {@link #CONVERGED} results may be used. */
public enum StopReason {
    CONVERGED("converged"),
    MAX_ITERATIONS("reached the iteration limit"),
    LINE_SEARCH_FAILED("line search found no decrease"),
    NOT_FINITE("values became infinite or NaN");

    private final String description;

    StopReason(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return description;
    }
}
