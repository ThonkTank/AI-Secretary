package de.thonktank.autosecretary.domain.usecase;

/** Atomic graph admission; no execution exists until the start action commits. */
public final class StartFlowCandidate {
    private final GraphFlowRuntime graph;
    public StartFlowCandidate(GraphFlowRuntime graph) { this.graph = java.util.Objects.requireNonNull(graph); }

    public StartFlowCandidateResult execute(String candidateId, Long chosenDelayMillis) {
        GraphFlowRuntime.Result result = graph.start(candidateId, chosenDelayMillis);
        return switch (result.status) {
            case CHANGED -> StartFlowCandidateResult.started(result.runId, result.reward);
            case DURATION_REQUIRED -> StartFlowCandidateResult.of(StartFlowCandidateResult.Status.DURATION_REQUIRED);
            case CAPACITY_UNAVAILABLE -> StartFlowCandidateResult.of(StartFlowCandidateResult.Status.CAPACITY_CHANGED);
            case NOT_FOUND -> StartFlowCandidateResult.of(StartFlowCandidateResult.Status.NOT_FOUND);
            case UNCHANGED -> StartFlowCandidateResult.of(StartFlowCandidateResult.Status.STALE_CANDIDATE);
        };
    }
}
