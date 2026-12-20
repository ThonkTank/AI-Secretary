package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;

import java.time.LocalDate;
import java.time.LocalTime;

/** Gives prompt tests in the agent package access to the package-private app composition. */
public final class AssistantRoomFixture {
    public final CatalogUseCases catalog;
    public final TodayUseCases today;
    public final TransactionRunner transactions;
    private int sequence;

    public AssistantRoomFixture(AppDatabase database, LocalDate date) {
        Clock clock = new Clock() {
            @Override public LocalDate today() { return date; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        var app = new ApplicationUseCaseComposition(database, clock,
                () -> "routine-" + ++sequence, ComboPolicySource.defaults());
        catalog = app.catalog;
        today = app.today;
        transactions = app.transactions;
    }
}
