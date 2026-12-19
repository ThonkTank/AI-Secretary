package de.thonktank.autosecretary.timer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Creates a countdown inside the caller's persistence transaction; no platform effects. */
public final class TimerSessionStarter {
    public static final class Start {
        private final TimerSession created;
        private final List<TimerSession> replaced;

        private Start(TimerSession created, List<TimerSession> replaced) {
            this.created = created;
            this.replaced = replaced;
        }

        public TimerSession created() { return created; }
        public List<TimerSession> replaced() { return replaced; }
    }

    private final TimerClock clock;

    TimerSessionStarter(TimerClock clock) {
        this.clock = clock;
    }

    public Start start(TimerSessionStore store, String stepId, String title,
                       TimerSession.Kind kind, int seconds) {
        if (seconds < 1) throw new IllegalArgumentException("Timer must be positive");
        if (!store.canStartForStep(stepId)) return null;
        List<TimerSession> replaced = new ArrayList<>();
        for (TimerSession existing : store.forStep(stepId)) {
            if (existing.kind != kind) continue;
            if (existing.state != TimerSession.State.FINISHED) return null;
            replaced.add(existing);
        }
        int boot = clock.requireBootCount();
        for (TimerSession old : replaced) store.delete(old.id);
        String id = UUID.randomUUID().toString();
        long duration = seconds * 1000L;
        TimerSession created = new TimerSession(id, stepId, title, kind,
                TimerSession.State.RUNNING, seconds, duration, clock.elapsedRealtime() + duration,
                clock.epochMillis() + duration, 10_000 + (id.hashCode() & 0x3fffffff), false, boot);
        store.put(created);
        return new Start(created, List.copyOf(replaced));
    }
}
