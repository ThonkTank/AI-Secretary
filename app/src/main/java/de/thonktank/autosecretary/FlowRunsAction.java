package de.thonktank.autosecretary;

/** Closed interaction boundary for the operational flow-run screen. */
public final class FlowRunsAction {
    public enum Kind { REFRESH, PRESENT_AT, READY_AT, ACKNOWLEDGE_ERROR }

    public final Kind kind;
    public final String runId;
    public final long epochMillis;
    public final long errorId;
    public final String waitId;

    private FlowRunsAction(Kind kind, String runId, String waitId, long epochMillis, long errorId) {
        this.kind = kind;
        this.runId = runId;
        this.waitId = waitId;
        this.epochMillis = epochMillis;
        this.errorId = errorId;
    }

    public static FlowRunsAction refresh() {
        return new FlowRunsAction(Kind.REFRESH, "", "", 0L, 0L);
    }

    public static FlowRunsAction presentAt(long epochMillis) {
        if (epochMillis < 0L) throw new IllegalArgumentException("Presentation time is required");
        return new FlowRunsAction(Kind.PRESENT_AT, "", "", epochMillis, 0L);
    }

    public static FlowRunsAction readyAt(String runId, String waitId, long epochMillis) {
        if (epochMillis < 0L) throw new IllegalArgumentException("Ready time is required");
        return new FlowRunsAction(Kind.READY_AT, required(runId), required(waitId), epochMillis, 0L);
    }

    public static FlowRunsAction acknowledgeError(long errorId) {
        return new FlowRunsAction(Kind.ACKNOWLEDGE_ERROR, "", "", 0L, errorId);
    }

    private static String required(String value) {
        if (value == null || value.trim().isEmpty())
            throw new IllegalArgumentException("Flow run and wait identity are required");
        return value;
    }
}
