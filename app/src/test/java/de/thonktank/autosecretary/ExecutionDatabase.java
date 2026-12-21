package de.thonktank.autosecretary;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;

import org.junit.rules.ExternalResource;

/** One isolated Room database per test. Commands and independent inspections share its rows. */
public final class ExecutionDatabase extends ExternalResource {
    AppDatabase database;
    RoomRepositoryFixture repository;

    @Override protected void before() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
    }

    ApplicationUseCaseComposition app(Clock clock, IdGenerator ids) {
        return app(clock, ids, ComboPolicySource.defaults());
    }

    ApplicationUseCaseComposition app(Clock clock, IdGenerator ids, ComboPolicySource policies) {
        return new ApplicationUseCaseComposition(database, clock, ids, policies);
    }

    @Override protected void after() {
        database.close();
    }
}
