package de.thonktank.autosecretary.domain.transaction;

import java.util.List;

/** Executes one application operation atomically without widening its persistence ports. */
public interface TransactionRunner {
    @FunctionalInterface
    interface Transaction<T> { T execute(); }

    <T> T inTransaction(Transaction<T> operation);

    /** STEP is an occurrence-step ID, FLOW_STEP is a runtime-step ID, ROLLOVER takes an ISO planning day. */
    enum Owner { STEP, OCCURRENCE, TASK, FLOW_STEP, FLOW_RUN, ROLLOVER }

    /** Add an execution owner discovered inside an already active transaction. */
    default void trackExecution(Owner owner, String id) {}

    /** Register all owners before the first change in a multi-occurrence command. */
    default void trackOccurrences(List<String> ids) {
        for (String id : ids) trackExecution(Owner.OCCURRENCE, id);
    }

    /** Capture timers before deleting any task in the batch. */
    default void trackTasks(List<String> ids) {
        for (String id : ids) trackExecution(Owner.TASK, id);
    }

    /** Changes execution ownership or progress and commits dependent execution state with it. */
    default <T> T inExecutionTransaction(Owner owner, String id, Transaction<T> operation) {
        return inTransaction(() -> {
            trackExecution(owner, id);
            return operation.execute();
        });
    }
}
