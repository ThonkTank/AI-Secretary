package de.thonktank.autosecretary.domain.model;

/** A prior open execution. Any resumption protects its work, but not an obsolete timer. */
public final class SettlementCandidate {
    public final Occurrence occurrence;
    public final boolean preserved;

    public SettlementCandidate(Occurrence occurrence, boolean preserved) {
        if (occurrence.kind == OccurrenceKind.FLOW_STEP || occurrence.state != OccurrenceState.OPEN)
            throw new IllegalArgumentException("Expected an open non-flow execution");
        this.occurrence = occurrence;
        this.preserved = preserved;
    }
}
