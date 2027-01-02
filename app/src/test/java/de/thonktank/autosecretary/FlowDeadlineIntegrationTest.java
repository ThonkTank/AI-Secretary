package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;
import androidx.room.Room;
import de.thonktank.autosecretary.calendar.*;
import de.thonktank.autosecretary.data.observable.*;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.*;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.presentation.shell.AppShellScreenState;
import de.thonktank.autosecretary.presentation.today.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Clock -> scheduler -> invalidation -> production preparation -> Room -> model -> renderer. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = {26, 35})
public final class FlowDeadlineIntegrationTest {
    @Rule public final InstantTaskExecutorRule instant = new InstantTaskExecutorRule();
    private ActivityController<Activity> host;
    private AppDatabase database;
    private ApplicationUseCaseComposition app;
    private TodayViewModel model;
    private PresentationInvalidationSource invalidations;
    private DashboardRenderer renderer;
    private LinearLayout content;
    private ScrollView scroll;
    private long now = java.time.Instant.parse("2026-09-17T12:00:00Z").toEpochMilli();
    private int sequence, wakes;
    private final Clock clock = new Clock() {
        public LocalDate today() { return Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate(); }
        public LocalTime time() { return LocalTime.NOON; }
    };
    private final AppLogger logger = new AppLogger() {
        public void info(String tag, String message) { }
        public void error(String tag, String message, Throwable error) { throw new AssertionError(message, error); }
    };

    @Before public void setup() {
        host = Robolectric.buildActivity(Activity.class).setup();
        database = Room.inMemoryDatabaseBuilder(host.get(), AppDatabase.class).allowMainThreadQueries()
                .setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build();
        app = new ApplicationUseCaseComposition(database, clock, () -> now,
                () -> "deadline-" + ++sequence, ComboPolicySource.defaults());
    }
    @After public void close() {
        if (model != null) model.onCleared();
        if (invalidations != null) invalidations.close();
        host.pause().stop().destroy(); database.close();
    }

    @Test public void hiddenSheetAppearsAtDeadlineThroughTheInitialSubscription() {
        start(true); mount(); assertHidden();
        advance(999); assertHidden(); assertEquals(0, wakes);
        advance(1); assertStep(); assertEquals(1, wakes);
        advance(2_000); assertStep(); assertEquals(1, wakes); assertEquals(0, xp());
    }

    @Test public void extendingAndShorteningWaitReplaceThePublishedDeadline() {
        String run = start(true); mount();
        String wait = model.state().getValue().today().flowRuns.get(0).steps.get(0).waitId;
        model.dispatch(new TodayAction.AdjustFlowWait(run, wait, now + 5_000)); drain();
        advance(1_000); assertHidden(); assertEquals(0, wakes);
        model.dispatch(new TodayAction.AdjustFlowWait(run, wait, now + 1_000)); drain();
        advance(999); assertHidden();
        advance(1); assertStep(); assertEquals(1, wakes);
        advance(4_000); assertEquals(1, wakes); assertEquals(0, xp());
    }

    @Test public void backgroundCancelsTheWakeAndResumeCatchesUpWithoutManualRefresh() {
        start(true); mount(); assertHidden(); model.setFlowForeground(false);
        advance(2_000); assertHidden(); assertEquals(0, wakes);
        model.setFlowForeground(true); drain(); assertStep(); assertEquals(1, wakes);
        model.setFlowForeground(false); model.setFlowForeground(true); drain();
        assertStep(); assertEquals(1, wakes); assertEquals(0, xp());
    }

    @Test public void finalWaitShowsCollectionOnlyAndRepeatedRefreshNeverPaysTwice() {
        String run = start(false); mount(); assertHidden();
        advance(1_000);
        openReadySheet();
        FocusTaskUiModel focus = model.state().getValue().today().focus;
        assertNotNull(focus); assertTrue(focus.steps.isEmpty()); assertEquals(1, focus.chains.size());
        assertEquals(FlowChainUiModel.Mode.READY, focus.chains.get(0).mode);
        assertTrue(hasText(content, "Buntwäsche")); assertEquals(0, xp());
        model.dispatch(new TodayAction.CollectFlow(run)); drain();
        int paid = xp(); assertTrue(paid > 0); assertHidden();
        model.setFlowForeground(false); model.setFlowForeground(true); advance(2_000);
        model.dispatch(new TodayAction.CollectFlow(run)); drain();
        assertEquals(paid, xp()); assertHidden();
    }

    @Test public void startingCandidateFromTodayUsesTheChosenDelayInMillis() {
        String candidate = createCandidate(true, FlowDelayPolicy.rememberLast(1_000));
        mount();
        model.dispatch(new TodayAction.StartFlowCandidate(candidate, 3_000L));
        drain();
        assertHidden();
        advance(2_999);
        assertHidden();
        advance(1);
        assertStep();
        assertEquals(1, wakes);
    }

    @Test public void minuteTickRetriesFailedReadAfterTwoDayChangesUntilPublication() {
        LocalDate initial = clock.today();
        LocalDate next = initial.plusDays(1);
        LocalDate last = next.plusDays(1);
        List<LocalDate> prepared = new ArrayList<>();
        Runnable[] tick = new Runnable[1];
        RuntimeException failure = new IllegalStateException("calendar read");
        var calendar = new CalendarDataSource() {
            boolean failNext;
            int reads;
            public CalendarResult loadToday() {
                reads++;
                if (failNext) {
                    failNext = false;
                    throw failure;
                }
                return new CalendarResult.Success(List.of(new CalendarEventSnapshot("", clock.today().toString(), null)));
            }
            public Subscription observeChanges(Runnable observer) { return () -> { }; }
        };
        mount(calendar, observer -> { tick[0] = observer; return () -> { }; }, () -> {
            if (clock.today().equals(initial)) return;
            prepared.add(clock.today());
            if (prepared.size() == 1) now += TimeUnit.DAYS.toMillis(1);
        }, new AppLogger() {
            public void info(String tag, String message) { }
            public void error(String tag, String message, Throwable error) {
                if (error != failure || !"TodayViewModel".equals(tag) || !"Today projection failed".equals(message))
                    throw new AssertionError(message, error);
            }
        });
        int initialReads = calendar.reads;
        calendar.failNext = true;
        now += TimeUnit.DAYS.toMillis(1);
        tick[0].run();
        assertEquals(List.of(next, last), prepared);
        assertEquals(initialReads + 1, calendar.reads);
        assertEquals(host.get().getString(R.string.calendar_error),
                model.state().getValue().today().calendar.get(0).title);
        TodayRequest error = model.state().getValue().firstRequest();
        assertNotNull(error);
        assertEquals(TodayRequest.Kind.ERROR, error.kind);
        model.dispatch(new TodayAction.AcknowledgeRequest(error.id));
        assertNull(model.state().getValue().firstRequest());

        now += 60_000;
        tick[0].run();
        drain();
        assertEquals(List.of(next, last, last), prepared);
        assertEquals(last.toString(), model.state().getValue().today().calendar.get(0).title);
        now += 60_000;
        tick[0].run();
        drain();
        assertEquals(List.of(next, last, last), prepared);
        assertEquals(initialReads + 2, calendar.reads);
    }

    private String start(boolean nextStep) {
        return app.flows.runtime.start(createCandidate(nextStep, FlowDelayPolicy.fixed(1_000)), null).runId;
    }

    private String createCandidate(boolean nextStep, FlowDelayPolicy delay) {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Wäsche")
                .addStep("Buntwäsche", delay);
        if (nextStep) {
            draft = draft.addStep("Aufhängen", FlowDelayPolicy.fixed(0));
            draft = draft.withGraph(draft.graph.join(List.of(draft.graph.stepIds.get(0)), draft.graph.stepIds.get(1)));
        }
        app.flows.saveGraph.execute(draft.edit()); app.today.materializeDue.execute();
        return app.today.loadDashboard.execute(clock.today()).flowTaskSheets.get(0).entries.get(0).targetId;
    }

    private void mount() {
        CalendarDataSource calendar = new CalendarDataSource() {
            public CalendarResult loadToday() { return new CalendarResult.Success(List.of()); }
            public Subscription observeChanges(Runnable observer) { return () -> { }; }
        };
        mount(calendar, observer -> () -> { }, () -> { }, logger);
    }

    private void mount(CalendarDataSource calendar, MinuteTicker ticker, Runnable rescheduleWake, AppLogger logger) {
        UiPreferences preferences = new UiPreferences(host.get(), logger);
        ClockInvalidationSource signals = new ClockInvalidationSource(
                () -> now, () -> ZoneOffset.UTC, ticker);
        invalidations = new PresentationInvalidationSource(new DatabaseInvalidationSource(database),
                new CalendarInvalidationSource(calendar), new PreferenceInvalidationSource(preferences), signals, Runnable::run);
        AndroidUiTextProvider texts = new AndroidUiTextProvider(host.get());
        DashboardPresenter presenter = new DashboardPresenter(app.today.loadDashboard,
                DashboardTexts.projection(texts), app.currentDay(rescheduleWake));
        FlowDeadlineScheduler deadlines = new FlowDeadlineScheduler(new Handler(Looper.getMainLooper()),
                () -> now, () -> { wakes++; signals.materializeForeground(); });
        model = new TodayViewModel(app.today, app.catalog, presenter, calendar, preferences, clock, logger,
                texts, invalidations, null, destination -> { }, new SavedStateHandle(), new DirectExecutor(),
                Runnable::run, app.flows, deadlines);
        scroll = new ScrollView(host.get()); content = new LinearLayout(host.get());
        content.setOrientation(LinearLayout.VERTICAL); scroll.addView(content); host.get().setContentView(scroll);
        renderer = new DashboardRenderer(host.get(), scroll, content, model::dispatch,
                action -> fail("Unexpected options action"), "test", new RewardAnchorRegistry(),
                action -> fail("Unexpected all-tasks action"), (filter, order) -> { });
        model.setFlowForeground(true); drain();
    }

    private void advance(long millis) {
        now += millis; ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(millis)); drain();
    }
    private void drain() {
        ShadowLooper.idleMainLooper();
        assertFalse(model.state().getValue().loading);
        assertTrue(model.state().getValue().requests.toString(), model.state().getValue().requests.isEmpty());
        renderer.render(new AppShellScreenState(NavigationDestination.TASK_LIST,
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT)), model.state().getValue(), null, null);
        scroll.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, 480, 900);
        ShadowLooper.idleMainLooper();
    }
    private int xp() { return app.today.loadDashboard.execute(clock.today()).xp; }
    private void assertHidden() {
        assertNull(model.state().getValue().today().focus);
        assertFalse(hasText(content, "Wäsche")); assertFalse(hasText(content, "Buntwäsche: Aufhängen"));
    }
    private void openReadySheet() {
        var today = model.state().getValue().today();
        if (today.focus == null) {
            assertEquals(1, today.openTasks.size());
            model.dispatch(new TodayAction.SelectTask(today.openTasks.get(0).row.actionTarget.item));
            drain();
        }
    }
    private void assertStep() {
        openReadySheet();
        assertNotNull(model.state().getValue().today().focus);
        assertEquals(1, model.state().getValue().today().focus.steps.size());
        assertTrue("Visible step tree: " + textTree(content), hasText(content, "Buntwäsche: Aufhängen"));
    }
    private String textTree(View view) {
        String result = view instanceof TextView ? ((TextView) view).getText() + "[" + view.getVisibility() + "] " : "";
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
            result += textTree(((ViewGroup) view).getChildAt(i));
        return result;
    }
    private boolean hasText(View view, String text) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
            if (hasText(((ViewGroup) view).getChildAt(i), text)) return true;
        return false;
    }
    private static final class DirectExecutor extends AbstractExecutorService {
        private boolean closed;
        public void shutdown() { closed = true; }
        public List<Runnable> shutdownNow() { closed = true; return List.of(); }
        public boolean isShutdown() { return closed; }
        public boolean isTerminated() { return closed; }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return closed; }
        public void execute(Runnable action) { if (closed) throw new IllegalStateException(); action.run(); }
    }
}
