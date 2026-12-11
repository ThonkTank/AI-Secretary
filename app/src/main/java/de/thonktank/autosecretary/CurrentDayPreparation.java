package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.usecase.ActivateReadyFlows;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.SettlePreviousPartialOccurrences;

import java.time.LocalDate;

/** Owns current-day write order; explicit dated dashboard reads remain read-only. */
public final class CurrentDayPreparation {
    private static final int MAX_ATTEMPTS = 3;
    private final Clock clock;
    private final LoadDashboard dashboard;
    private final MaterializeDueOccurrences materialization;
    private final SettlePreviousPartialOccurrences settlement;
    private final ApplyComboDecay decay;
    private final ActivateReadyFlows activation;
    private final Runnable rescheduleWake;

    public CurrentDayPreparation(Clock clock, LoadDashboard dashboard,
                                 MaterializeDueOccurrences materialization,
                                 SettlePreviousPartialOccurrences settlement, ApplyComboDecay decay,
                                 ActivateReadyFlows activation, Runnable rescheduleWake) {
        this.clock = clock;
        this.dashboard = dashboard;
        this.materialization = materialization;
        this.settlement = settlement;
        this.decay = decay;
        this.activation = activation;
        this.rescheduleWake = rescheduleWake == null ? () -> { } : rescheduleWake;
    }

    // Plain immutable values: the native unshrunk instrumentation APK cannot resolve
    // the R8 RecordTag used by Java record desugaring.
    private static final class Prepared {
        private final LocalDate date;
        private final boolean changed;

        private Prepared(LocalDate date, boolean changed) {
            this.date = date;
            this.changed = changed;
        }

        LocalDate date() { return date; }
        boolean changed() { return changed; }
    }

    public static final class Snapshot {
        private final LocalDate date;
        private final Dashboard dashboard;

        public Snapshot(LocalDate date, Dashboard dashboard) {
            this.date = date;
            this.dashboard = dashboard;
        }

        public LocalDate date() { return date; }
        public Dashboard dashboard() { return dashboard; }
    }

    public boolean prepare() { return prepareDay().changed(); }

    public LocalDate prepareDate() { return prepareDay().date(); }

    public Snapshot readCurrent() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            LocalDate date = prepareDay().date();
            Dashboard value = dashboard.execute(date);
            if (date.equals(clock.today())) return new Snapshot(date, value);
        }
        throw unstableDay();
    }

    private Prepared prepareDay() {
        boolean changed = false;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            LocalDate date = clock.today();
            changed |= settlement != null && settlement.execute(date);
            MaterializeDueOccurrences.PreparationResult result = materialization.executePrepared(date);
            if (result == MaterializeDueOccurrences.PreparationResult.DAY_CHANGED) continue;
            changed |= result == MaterializeDueOccurrences.PreparationResult.CHANGED;
            changed |= decay != null && decay.execute(date);
            changed |= activateReadyFlows();
            if (date.equals(clock.today())) return new Prepared(date, changed);
        }
        throw unstableDay();
    }

    public boolean activateReadyFlows() {
        boolean changed = activation != null && activation.execute();
        rescheduleWake.run();
        return changed;
    }

    private static IllegalStateException unstableDay() {
        return new IllegalStateException("Local day changed repeatedly during preparation");
    }
}
