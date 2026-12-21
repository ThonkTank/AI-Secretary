package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.repository.FlowRunReader;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.util.List;

/** Monitor snapshot. Proposed starts and today's placements belong to the sheets. */
public final class LoadFlowRuns {
    private final FlowRunReader runs;
    private final TransactionRunner transactions;

    public LoadFlowRuns(FlowRunReader runs, TransactionRunner transactions) {
        this.runs = runs;
        this.transactions = transactions;
    }

    public List<FlowRunSummary> execute() {
        return transactions.inTransaction(runs::visibleRuns);
    }
}
