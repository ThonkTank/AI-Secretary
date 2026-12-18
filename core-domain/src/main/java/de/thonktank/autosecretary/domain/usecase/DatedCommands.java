package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.function.Function;

/**
 * Capture the local day once, after entering the writer. Nested operations receive
 * that day explicitly. Deadlines still use elapsed or wall time at the point of use.
 */
final class DatedCommands {
    private final TransactionRunner transactions;
    private final Clock clock;

    DatedCommands(TransactionRunner transactions, Clock clock) {
        this.transactions = transactions;
        this.clock = clock;
    }

    <T> T run(Function<LocalDate, T> command) {
        return transactions.inTransaction(() -> command.apply(clock.today()));
    }

    <T> T run(TransactionRunner.Owner owner, String id, Function<LocalDate, T> command) {
        return transactions.inExecutionTransaction(owner, id, () -> command.apply(clock.today()));
    }
}
