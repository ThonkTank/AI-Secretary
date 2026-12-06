package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner;
import de.thonktank.autosecretary.presentation.tasklist.TaskListSavedControls;

import android.os.Bundle;

import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementPresentationState;
import de.thonktank.autosecretary.presentation.management.TaskManagementRequest;
import de.thonktank.autosecretary.presentation.management.TaskManagementSavedStateAdapter;
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.StepEditDraft;
import de.thonktank.autosecretary.presentation.today.StepNoteDraft;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.presentation.today.TodayRequest;
import de.thonktank.autosecretary.presentation.today.TaskActionTarget;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;
import de.thonktank.autosecretary.presentation.legacy.LegacyStateFlowBinder;
import de.thonktank.autosecretary.presentation.shell.AppShellAction;
import de.thonktank.autosecretary.presentation.shell.AppShellViewModel;
import de.thonktank.autosecretary.presentation.shell.AppAppearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.view.View;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource;
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource;
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource;
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiThemeMode;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field;
import de.thonktank.autosecretary.editor.TaskEditorStateReducer;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.RestTimerPolicy;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.DashboardUiMapper;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import de.thonktank.autosecretary.presentation.navigation.AppNavigator;
import de.thonktank.autosecretary.presentation.navigation.TaskEditorNavigator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CopyOnWriteArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class PresentationStateRobolectricTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 15);

    @Rule public final TestRule instantExecutors = new InstantTaskExecutorRule();

    private Context context;
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition tasks;
    private DashboardPresenter presenter;
    private UiPreferences preferences;
    private final FixedClock clock = new FixedClock();
    private final RecordingLogger logger = new RecordingLogger();
    private final AtomicInteger ids = new AtomicInteger();
    private TodayViewModel viewModel;
    private MainActivity dialogHostActivity;
    private TaskEditorViewModel editorViewModel;
    private PresentationInvalidationSource invalidationSource;
    private CalendarInvalidationSource calendarInvalidations;
    private ClockInvalidationSource clockInvalidations;
    private Runnable clockTick;
    private final List<String> databaseQueries = new CopyOnWriteArrayList<>();

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteSharedPreferences("forest_ui");
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .setQueryCallback((sql, arguments) -> databaseQueries.add(sql), Runnable::run)
                .build();
        repository = new RoomRepositoryFixture(database);
        IdGenerator idGenerator = () -> "presentation-" + ids.incrementAndGet();
        tasks = new ApplicationUseCaseComposition(database, clock,
                idGenerator,
                de.thonktank.autosecretary.domain.repository.ComboPolicySource.defaults());
        presenter = new DashboardPresenter(clock, tasks.today.loadDashboard, tasks.today.materializeDue,
                new DashboardUiMapper(new AndroidUiTextProvider(context)));
        preferences = new UiPreferences(context, logger);
    }

    @After public void tearDown() {
        if (viewModel != null) viewModel.onCleared();
        if (editorViewModel != null) editorViewModel.onCleared();
        if (invalidationSource != null) invalidationSource.close();
        database.close();
        context.deleteSharedPreferences("forest_ui");
    }

    @Test public void orphanNoteDraftRestoresAcrossOwnersAndCancelDoesNotWrite() {
        String stepId = orphanNoteStep();
        SavedStateHandle handle = new SavedStateHandle();
        viewModel = newViewModel(handle, new DirectExecutor());
        viewModel.dispatch(TodayAction.editStep(stepId));
        ShadowLooper.idleMainLooper();
        assertEquals("40 kg", noteDraft().text);
        viewModel.changeStepNote("42 kg\nSitz 7");
        viewModel.onCleared();
        invalidationSource.close();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals("42 kg\nSitz 7", noteDraft().text);
        viewModel.cancelStepDialog();
        assertNull(noteDraft());
        assertEquals("40 kg", tasks.today.editStepNote.load(stepId).note);
    }

    @Test public void quickNoteSaveUpdatesTheTemplateAndEmptyTextClearsIt() {
        String stepId = noteStep();
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());
        viewModel.dispatch(TodayAction.editStep(stepId));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().step.withNote("42 kg")); viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertEquals("42 kg", tasks.today.editStepNote.load(stepId).note);
        String templateId = repository.steps.findOccurrenceStep(stepId).sourceTemplateId;
        assertEquals("42 kg", repository.steps.findTemplate(templateId).note);
        viewModel.dispatch(TodayAction.editStep(stepId));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().step.withNote("")); viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("", repository.steps.findTemplate(templateId).note);
    }

    @Test public void quickNoteFailureRetainsDraftAndAllowsRetryAfterRestoration() {
        String stepId = noteStep();
        SavedStateHandle handle = legacyNoteDialog(stepId, "40 kg", "");
        viewModel = newViewModel(handle, new DirectExecutor());
        viewModel.changeStepNote("42 kg");
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_note BEFORE UPDATE OF note ON task_steps BEGIN SELECT RAISE(ABORT,'injected'); END");
        viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        de.thonktank.autosecretary.presentation.today.StepNoteDraft failed = noteDraft();
        assertEquals("42 kg", failed.text);
        assertFalse(failed.error.isEmpty());
        assertEquals("40 kg", tasks.today.editStepNote.load(stepId).note);
        android.os.Bundle saved = failed.saved();
        saved.putBoolean("saving", true);
        viewModel.onCleared();
        invalidationSource.close();
        viewModel = newViewModel(restoredDialog("note", saved),
                new DirectExecutor());
        assertEquals("42 kg", noteDraft().text);
        assertFalse(noteDraft().saving);
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_note");
        viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull(noteDraft());
        assertEquals("42 kg", tasks.today.editStepNote.load(stepId).note);
    }

    @Test public void repeatedOpensKeepTheFirstTargetAndCanceledCallbacksCannotReplaceIt() {
        String id = noteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        viewModel.dispatch(TodayAction.editStep(id));
        viewModel.dispatch(TodayAction.editStep("missing"));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertEquals(id, stepDraft().id);
        assertNull(value().firstRequest());

        viewModel.cancelStepDialog();
        viewModel.dispatch(TodayAction.editStep("missing"));
        worker.runAll(); // An error is now waiting for delivery on the main thread.
        viewModel.cancelStepDialog();
        viewModel.dispatch(TodayAction.editStep(id));
        viewModel.dispatch(TodayAction.editStep("also missing"));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertEquals(id, stepDraft().id);
        assertNull(noteDraft());
        assertNull(value().firstRequest());
    }

    @Test public void navigationDropsPendingLoadsAndKeepsAnAlreadyOpenDraft() {
        String id = orphanNoteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        viewModel.dispatch(TodayAction.editStep(id));
        worker.runAll(); // Main-thread delivery is still queued.
        viewModel.setStepDialogsAvailable(false);
        viewModel.dispatch(TodayAction.editStep("missing"));
        viewModel.setStepDialogsAvailable(true);
        ShadowLooper.idleMainLooper();
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertNull(value().firstRequest());

        viewModel.dispatch(TodayAction.editStep(id));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        viewModel.changeStepNote("Ungespeichert");
        viewModel.setStepDialogsAvailable(false);
        viewModel.setStepDialogsAvailable(true);
        assertEquals("Ungespeichert", noteDraft().text);
    }

    @Test public void clearedSaveCommitsOnceWithoutChangingTheRestoredDraft() {
        String id = orphanNoteStep();
        SavedStateHandle handle = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(handle, worker);
        viewModel.dispatch(TodayAction.editStep(id));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        viewModel.changeStepNote("42 kg");
        viewModel.saveStepDialog();
        assertEquals(1, worker.pendingCount());
        viewModel.saveStepDialog();
        assertEquals(1, worker.pendingCount());
        StepNoteDraft saving = noteDraft();
        assertTrue(saving.saving);
        viewModel.onCleared();
        worker.runAll(); // Accepted database write finishes after clearing its owner.
        ShadowLooper.idleMainLooper();
        assertSame(saving, noteDraft());
        assertEquals("42 kg", tasks.today.editStepNote.load(id).note);

        invalidationSource.close();
        viewModel = newViewModel(handle, new DirectExecutor());
        StepNoteDraft restored = noteDraft();
        assertEquals("42 kg", restored.text);
        assertFalse(restored.saving);
    }

    @Test public void lateStepSaveFailureCannotReopenAClearedDialog() {
        String id = noteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        viewModel.dispatch(TodayAction.editStep(id));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().step.withText("Entwurf"));
        database.steps().deleteTemplate(repository.steps.findOccurrenceStep(id).sourceTemplateId);
        viewModel.saveStepDialog();
        StepEditDraft saving = stepDraft();
        assertTrue(saving.saving);
        viewModel.onCleared();
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertSame(saving, value().stepDialog);
        assertNull(value().firstRequest());
    }

    private static SavedStateHandle restoredDialog(String kind, android.os.Bundle draft) {
        android.os.Bundle slot = new android.os.Bundle();
        slot.putBundle(kind, draft);
        return new SavedStateHandle(Collections.singletonMap("today.stepDialog", slot));
    }

    private static SavedStateHandle legacyNoteDialog(String id, String text, String error) {
        Bundle note = new Bundle();
        note.putString("id", id);
        note.putString("text", text);
        note.putString("error", error);
        return restoredDialog("note", note);
    }

    @Test public void fullEditorRestoresItsErrorAndStaysClosedAfterCancel() {
        String id = noteStep();
        StepEditDraft full = StepEditDraft.from(tasks.today.editStep.load(id));
        SavedStateHandle handle = restoredDialog("step",
                full.change(full.step.withText("")).status("Fehler", true).saved());
        viewModel = newViewModel(handle, new DirectExecutor());
        StepEditDraft restored = stepDraft();
        assertEquals(full.original, restored.original);
        assertEquals("", restored.step.text);
        assertTrue(restored.validated);
        assertEquals("Fehler", restored.error);
        assertFalse(restored.saving);
        assertNull(noteDraft());
        viewModel.cancelStepDialog();
        viewModel.onCleared();
        invalidationSource.close();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertNull(value().stepDialog);
    }

    @Test public void hostRetainsNoteAcrossNavigationAndPresentsQueuedRequestAfterDismissal() throws Exception {
        SavedStateHandle saved = legacyNoteDialog("step", "Entwurf", "");
        viewModel = newViewModel(saved, new DirectExecutor());
        try (AutoCloseable windows = visibleTestWindows();
                ActivityController<MainActivity> host = Robolectric.buildActivity(MainActivity.class)) {
            MainActivity activity = host.get();
            mountTodayHost(host);
            Dialog firstNote = awaitStepEditorWindow();

            AppShellViewModel shell = new ViewModelProvider(activity).get(AppShellViewModel.class);
            shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.OPTIONS));
            awaitDialogState(() -> !firstNote.isShowing(), "Note window must close outside Today");
            viewModel.dispatch(TodayAction.requestClose("other", "Andere Aufgabe"));
            AlertDialog outsideToday = awaitConfirmationWindow();
            assertEquals("Entwurf", noteDraft().text);
            outsideToday.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            awaitDialogState(() -> !outsideToday.isShowing() && value().firstRequest() == null,
                    "Dismissed outside-Today confirmation must be acknowledged");

            shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.TODAY));
            Dialog returnedNote = awaitStepEditorWindow();
            assertEquals("Entwurf", noteDraft().text);

            viewModel.dispatch(TodayAction.requestClose("task", "Aufgabe"));
            ShadowLooper.idleMainLooper();
            assertSame(returnedNote, ShadowDialog.getLatestDialog());
            assertTrue(returnedNote.isShowing());
            viewModel.cancelStepDialog();
            AlertDialog confirmation = awaitConfirmationWindow();
            awaitDialogState(() -> !returnedNote.isShowing(),
                    "Dismissed draft must release its Compose window");
            assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, value().firstRequest().kind);
            confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            awaitDialogState(() -> !confirmation.isShowing() && value().firstRequest() == null,
                    "Queued confirmation must be acknowledged after draft dismissal");
        }
    }

    @Test public void recreationKeepsVisibleConfirmationInFrontOfLateNoteDraft() throws Exception {
        String id = orphanNoteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        Dialog noteWindow;
        try (AutoCloseable windows = visibleTestWindows();
                ActivityController<MainActivity> host = Robolectric.buildActivity(MainActivity.class)) {
            mountTodayHost(host);
            viewModel.dispatch(TodayAction.editStep(id));
            viewModel.dispatch(TodayAction.requestClose("task", "Aufgabe"));
            AlertDialog original = awaitConfirmationWindow();
            assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, value().firstRequest().kind);

            worker.runAll();
            awaitDialogState(() -> noteDraft() != null,
                    "Loaded note must arrive behind the visible confirmation");
            assertEquals(id, noteDraft().id);
            assertSame(original, ShadowDialog.getLatestDialog());
            assertTrue(original.isShowing());

            MainActivity previousActivity = host.get();
            Configuration rotated = new Configuration(previousActivity.getResources().getConfiguration());
            rotated.orientation = rotated.orientation == Configuration.ORIENTATION_LANDSCAPE
                    ? Configuration.ORIENTATION_PORTRAIT : Configuration.ORIENTATION_LANDSCAPE;
            // Separate recreation from focus delivery so the paused frame can attach the new root.
            host.configurationChange(rotated).visible();
            assertFalse(previousActivity == host.get());
            assertVisibleTodayHost(host);
            host.windowFocusChanged(true);
            assertFalse(original.isShowing());
            AlertDialog recreated = awaitConfirmationWindow();
            assertFalse(original == recreated);
            assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, value().firstRequest().kind);
            recreated.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            awaitDialogState(() -> !recreated.isShowing() && value().firstRequest() == null,
                    "Recreated confirmation must be acknowledged before showing the draft");
            noteWindow = awaitStepEditorWindow();
            assertEquals("40 kg", noteDraft().text);
        }
        awaitDialogState(() -> !noteWindow.isShowing(),
                "Destroying the host must dismiss its Compose window");
    }

    @Test public void cancelInvalidatesAnOpenStillQueuedOnMain() throws Exception {
        String id = noteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        postStepOpenFromWorker(id);
        viewModel.cancelStepDialog();
        ShadowLooper.idleMainLooper();
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertNull(value().firstRequest());
    }

    @Test public void cancelDiscardsALoadedDraftStillWaitingForMainThreadDelivery() {
        String id = orphanNoteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        viewModel.dispatch(TodayAction.editStep(id));
        worker.runAll();

        viewModel.cancelStepDialog();
        ShadowLooper.idleMainLooper();

        assertNull(value().stepDialog);
        assertNull(value().firstRequest());
        assertEquals("40 kg", tasks.today.editStepNote.load(id).note);
    }

    @Test public void returnToTodayInvalidatesAnOpenStillQueuedOnMain() throws Exception {
        String id = noteStep();
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        postStepOpenFromWorker(id);
        viewModel.setStepDialogsAvailable(false);
        viewModel.setStepDialogsAvailable(true);
        ShadowLooper.idleMainLooper();
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertNull(value().firstRequest());
    }

    private void postStepOpenFromWorker(String id) throws Exception {
        java.util.concurrent.FutureTask<Void> dispatch = new java.util.concurrent.FutureTask<>(
                () -> viewModel.dispatch(TodayAction.editStep(id)), null);
        new Thread(dispatch).start();
        dispatch.get(5, TimeUnit.SECONDS);
    }

    private void mountTodayHost(ActivityController<MainActivity> host) {
        // Supply the controlled Today owner before the production host obtains it in onCreate.
        new ViewModelProvider(host.get(), new ViewModelProvider.Factory() {
            @Override public <T extends ViewModel> T create(Class<T> type) {
                return type.cast(viewModel);
            }
        }).get(TodayViewModel.class);
        host.setup();
        assertVisibleTodayHost(host);
    }

    private static AutoCloseable visibleTestWindows() {
        // Legacy Robolectric graphics omits the app-visible window flag even after setup/recreate.
        // Model foreground windows with explicit frames so recurring animations cannot stall idle().
        String key = "robolectric.areWindowsMarkedVisible";
        String previous = System.getProperty(key);
        boolean previouslyPaused = ShadowChoreographer.isPaused();
        Duration previousFrameDelay = ShadowChoreographer.getFrameDelay();
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        System.setProperty(key, "true");
        return () -> {
            try {
                // Drain host disposal before Robolectric clears the shared frame callback queue.
                ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(16));
            } finally {
                if (previous == null) System.clearProperty(key);
                else System.setProperty(key, previous);
                ShadowChoreographer.setFrameDelay(previousFrameDelay);
                ShadowChoreographer.setPaused(previouslyPaused);
            }
        };
    }

    private void assertVisibleTodayHost(ActivityController<MainActivity> host) {
        dialogHostActivity = host.get();
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(16));
        View editorHost = dialogHostActivity.findViewById(R.id.step_quick_editor_host);
        assertEquals(Lifecycle.State.RESUMED, dialogHostActivity.getLifecycle().getCurrentState());
        assertTrue(editorHost.isAttachedToWindow());
        assertEquals(View.VISIBLE, editorHost.getWindowVisibility());
    }

    private Dialog awaitStepEditorWindow() {
        awaitDialogState(() -> {
            Dialog latest = ShadowDialog.getLatestDialog();
            return latest != null && latest.isShowing() && !(latest instanceof AlertDialog);
        }, "Expected a visible Compose step editor");
        return ShadowDialog.getLatestDialog();
    }

    private AlertDialog awaitConfirmationWindow() {
        awaitDialogState(() -> {
            Dialog latest = ShadowDialog.getLatestDialog();
            return latest instanceof AlertDialog && latest.isShowing();
        }, "Expected a visible confirmation in front of the retained draft");
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private void awaitDialogState(java.util.function.BooleanSupplier expected, String message) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!expected.getAsBoolean() && System.nanoTime() < deadline) {
            ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(16));
            Thread.yield();
        }
        if (!expected.getAsBoolean()) {
            Dialog latest = ShadowDialog.getLatestDialog();
            fail(message + "; latest=" + (latest == null ? "none"
                    : latest.getClass().getName() + ", showing=" + latest.isShowing())
                    + "; draft=" + value().stepDialog + "; " + describeDialogHost()
                    + "\n" + PresentationTrace.describe());
        }
    }

    private String describeDialogHost() {
        if (dialogHostActivity == null) return "no activity";
        View host = dialogHostActivity.findViewById(R.id.step_quick_editor_host);
        return "hostLifecycle=" + dialogHostActivity.getLifecycle().getCurrentState()
                + ", attached=" + host.isAttachedToWindow()
                + ", windowVisibility=" + host.getWindowVisibility();
    }

    private String noteStep() {
        tasks.catalog.create.execute(new TaskDefinition("Notiz", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, 1, de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.singletonList(
                        de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0,
                                "Rudern", 0, de.thonktank.autosecretary.domain.model.StepAmount.setsReps(3, 12), "40 kg"))));
        tasks.today.materializeDue.execute();
        return repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).get(0).id;
    }

    private String orphanNoteStep() {
        String id = noteStep();
        database.steps().deleteTemplate(repository.steps.findOccurrenceStep(id).sourceTemplateId);
        return id;
    }

    @Test public void composerMergesCalendarAndTasksOutsideTheActivity() {
        TodayUiModel model = TodayUiModel.compose(
                DashboardFixtures.fullDashboard(), DashboardFixtures.calendarEvents());

        assertEquals(5, model.timeline.size());
        assertEquals("Urlaub", model.timeline.get(0).event.title);
        assertTrue(model.timeline.stream().filter(item -> item.task != null)
                .noneMatch(item -> model.completedToday.stream().anyMatch(done ->
                        done.occurrenceId.equals(item.task.itemId))));
        assertEquals(1, model.completedToday.size());
        assertEquals("occurrence-done", model.completedToday.get(0).occurrenceId);
        assertEquals("steps", model.focus.taskId());
    }

    @Test public void presentationCollectionsCannotBeMutated() {
        TodayUiModel model = TodayUiModel.compose(
                DashboardFixtures.fullDashboard(), DashboardFixtures.calendarEvents());
        try {
            model.completedToday.clear();
            fail("completed history must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertFalse(model.completedToday.isEmpty());
        }
        try {
            model.timeline.clear();
            fail("timeline must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertFalse(model.timeline.isEmpty());
        }
    }

    @Test public void navigationAndOpenEditorRestoreFromTheirOwnSavedStates() throws Exception {
        SavedStateHandle shellHandle = new SavedStateHandle();
        SavedStateHandle todayHandle = new SavedStateHandle();
        SavedStateHandle editorHandle = new SavedStateHandle();
        viewModel = newViewModel(todayHandle);
        editorViewModel = newEditorViewModel(editorHandle, new DirectExecutor());
        assertFalse(value().loading);

        TaskId migratedId = TaskId.of("migrated-ongoing");
        repository.catalog.insertTask(Task.restore(migratedId, "Bearbeitbar", Recurrence.INTERVAL,
                4, 0, true, "Fertig", false, false, clock.today(), null, null,
                clock.today(), 1_024L, false, null, TaskBoundKind.FOREVER, null, null,
                null, null, ""));
        repository.steps.insertTemplates(java.util.Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.template(
                        "ongoing-a", migratedId, 0, "A"),
                de.thonktank.autosecretary.testing.StepTestFixtures.template(
                        "ongoing-b", migratedId, 1, "B")));
        repository.catalog.putScheduleEntries(Collections.singletonList(
                new de.thonktank.autosecretary.domain.model.TaskScheduleEntry(
                        "ongoing-schedule", migratedId, TaskSlot.EVENING, 1_024L)));
        String taskId = repository.catalog.allTasks().get(0).id.value;

        AppShellViewModel shell = newShellViewModel(shellHandle);
        shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.OPTIONS));
        editorViewModel.dispatch(TaskEditorAction.open(taskId));
        assertTrue(editorValue().open && !editorValue().loading);
        assertEquals("Bearbeitbar", editorValue().title);
        assertEquals(4, editorValue().intervalDays);
        assertEquals(2, editorValue().stepStates.size());
        viewModel.onCleared();
        shell.onCleared();
        editorViewModel.onCleared();
        viewModel = null;
        editorViewModel = null;

        viewModel = newViewModel(todayHandle);
        shell = newShellViewModel(shellHandle);
        editorViewModel = newEditorViewModel(editorHandle, new DirectExecutor());
        assertEquals(NavigationDestination.OPTIONS, shell.state().getValue().navigation);
        assertTrue(editorValue().open);
        assertEquals(taskId, editorValue().taskId);
        shell.onCleared();
    }

    @Test public void shellOwnsRestoredNavigationAndAppearanceWithoutTodayMutation() {
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());
        SavedStateHandle handle = new SavedStateHandle();
        AppShellViewModel shell = newShellViewModel(handle);
        TodayUiModel todayBefore = value().today();

        shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.OPTIONS));
        preferences.setThemeMode(UiThemeMode.DARK);

        assertEquals(NavigationDestination.OPTIONS, shell.state().getValue().navigation);
        assertEquals(DayPalette.at(clock.time(), DayPalette.Mode.DARK).background,
                shell.state().getValue().palette.background);
        assertSame(todayBefore, value().today());
        shell.onCleared();

        shell = newShellViewModel(handle);
        assertEquals(NavigationDestination.OPTIONS, shell.state().getValue().navigation);
        assertEquals(DayPalette.at(clock.time(), DayPalette.Mode.DARK).background,
                shell.state().getValue().palette.background);
        shell.onCleared();
    }

    @Test public void shellPublishesMinuteTimeWithoutReloadingTodayContent() {
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());
        AppShellViewModel shell = newShellViewModel(new SavedStateHandle());
        TodayUiModel todayBefore = value().today();
        long before = shell.state().getValue().nowEpochMillis;

        clock.setTime(LocalTime.of(10, 16));
        clockTick.run();

        assertEquals(before + 60_000L, shell.state().getValue().nowEpochMillis);
        assertSame(todayBefore, value().today());
        shell.onCleared();
    }

    @Test public void duplicateCommandsAreIgnoredWhileTheFirstIsRunning() throws Exception {
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);

        EditorUiState draft = EditorUiState.create().withDraft("Einmal", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList());
        editorViewModel.dispatch(TaskEditorAction.save(draft));
        editorViewModel.dispatch(TaskEditorAction.save(draft));

        worker.runAll();
        assertFalse(editorValue().saving);
        assertEquals(1, repository.catalog.allTasks().size());
    }

    @Test public void refreshCompletesForTheRecreatedLifecycleOwnerWithoutDuplicateWork() {
        ManualExecutor worker = new ManualExecutor();
        AtomicInteger calendarLoads = new AtomicInteger();
        viewModel = newViewModel(new SavedStateHandle(), worker, calendarLoads);
        assertTrue(value().loading);
        assertEquals(1, worker.pendingCount());

        RecordingLifecycleOwner first = new RecordingLifecycleOwner();
        List<Boolean> firstStates = new ArrayList<>();
        LegacyStateFlowBinder.observe(first, viewModel.state(),
                state -> firstStates.add(state.loading));
        assertEquals(Collections.singletonList(true), firstStates);

        first.destroy();
        RecordingLifecycleOwner recreated = new RecordingLifecycleOwner();
        List<Boolean> recreatedStates = new ArrayList<>();
        LegacyStateFlowBinder.observe(recreated, viewModel.state(),
                state -> recreatedStates.add(state.loading));

        worker.runAll();

        assertFalse(value().loading);
        assertEquals(1, calendarLoads.get());
        assertEquals(0, worker.pendingCount());
        assertEquals(Collections.singletonList(true), firstStates);
        assertTrue(recreatedStates.get(0));
        assertFalse(recreatedStates.get(recreatedStates.size() - 1));
        assertEquals(1, Collections.frequency(recreatedStates, false));
        recreated.destroy();
    }

    @Test public void editorValidationErrorsStayInTypedEditorState() throws Exception {
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());

        editorViewModel.dispatch(TaskEditorAction.save(EditorUiState.create()));

        assertFalse(editorValue().issues.isEmpty());
        assertFalse(editorValue().saving);
    }

    @Test public void newTaskEditorOpensWithoutLoadingTheFlowCapacityCatalog() {
        repository.flows.putCapacityResource(new de.thonktank.autosecretary.domain.model.CapacityResource(
                "shared-rack", "Wäscheständer", 2));
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);

        editorViewModel.dispatch(TaskEditorAction.openNew());

        assertTrue(editorValue().open);
        assertFalse(editorValue().loading);
        assertFalse(editorValue().dirty);
        assertEquals(0, worker.pendingCount());
        assertEquals("Wäscheständer", repository.flows.findCapacityResource("shared-rack").name);
    }

    @Test public void dismissingAStillLoadingEditorPreventsStaleReopen() {
        TaskId id = TaskId.of("slow-editor");
        repository.catalog.insertTask(Task.restore(id, "Langsam", Recurrence.DAILY,
                1, 0, false, "", false, false, clock.today(), null, null,
                clock.today(), 1_024L, false, null, TaskBoundKind.FOREVER, null, null,
                null, null, ""));
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);

        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        assertTrue(editorValue().loading);
        editorViewModel.dispatch(TaskEditorAction.dismiss());
        worker.runAll();

        assertFalse(editorValue().open);
    }

    @Test public void savingDeletedTaskKeepsDraftAndExplainsTheMissingTask() {
        var definition = TaskDefinition.basic("Alt", TaskSlot.MORNING, Recurrence.ONCE, 1, 0,
                Collections.emptyList());
        TaskId id = new de.thonktank.autosecretary.domain.usecase.CreateTask(repository.catalog,
                repository.steps, repository.today, repository.transactions, clock, () -> "stale-task")
                .execute(definition);
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        var draft = editorValue().withDraft("Neuer Titel", TaskSlot.MORNING, Recurrence.ONCE,
                1, 0, Collections.emptyList());
        repository.catalog.deleteTask(id);
        editorViewModel.dispatch(TaskEditorAction.save(draft));
        assertTrue(editorValue().open);
        assertFalse(editorValue().saving);
        assertEquals("Neuer Titel", editorValue().title);
        assertTrue(editorValue().storageError.contains("existiert nicht mehr"));
        assertTrue(repository.catalog.allTasks().isEmpty());
    }

    @Test public void completedSaveCannotCloseANewerEditorGeneration() {
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);
        EditorUiState draft = EditorUiState.create().withDraft("Gespeichert",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, Collections.emptyList());

        editorViewModel.dispatch(TaskEditorAction.save(draft));
        editorViewModel.dispatch(TaskEditorAction.openNew());
        EditorUiState newer = editorValue();
        worker.runAll();

        assertEquals(1, repository.catalog.allTasks().size());
        assertSame(newer, editorValue());
        assertTrue(editorValue().open);
    }

    @Test public void interruptedWriteRestoresAsRetryableDraftInsteadOfPermanentSaving() {
        SavedStateHandle handle = new SavedStateHandle();
        ManualExecutor interruptedWorker = new ManualExecutor();
        editorViewModel = newEditorViewModel(handle, interruptedWorker);
        EditorUiState draft = EditorUiState.create().withDraft("Nicht verloren",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, Collections.emptyList());

        editorViewModel.dispatch(TaskEditorAction.save(draft));
        assertTrue(editorValue().saving);
        editorViewModel.onCleared();

        editorViewModel = newEditorViewModel(handle, new DirectExecutor());

        assertTrue(editorValue().open);
        assertFalse(editorValue().saving);
        assertEquals("Nicht verloren", editorValue().title);
        assertFalse(editorValue().storageError.isEmpty());
        editorViewModel.dispatch(TaskEditorAction.save(editorValue()));
        assertEquals(1, repository.catalog.allTasks().size());
    }

    @Test public void committedCreationRestoresWithoutDuplicatingOrResurrectingTheTask() {
        SavedStateHandle original = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(original, worker);
        editorViewModel.dispatch(TaskEditorAction.openNew());
        EditorUiState draft = EditorUiState.create().withDraft("Nur einmal",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, Collections.emptyList());
        editorViewModel.dispatch(TaskEditorAction.save(draft));
        Bundle beforeCommit = new Bundle(original.<Bundle>get("editor"));
        worker.runAll();
        TaskId created = repository.catalog.allTasks().get(0).id;

        for (boolean deleted : new boolean[]{false, true}) {
            if (deleted) repository.catalog.deleteTask(created);
            SavedStateHandle restored = new SavedStateHandle();
            restored.set("editor", new Bundle(beforeCommit));
            editorViewModel = newEditorViewModel(restored, new DirectExecutor());
            assertFalse(editorValue().open);
            assertEquals(deleted ? 0 : 1, repository.catalog.allTasks().size());
        }
    }

    @Test public void restoredEditorConflictKeepsChoicesAndRechecksNewerChanges() {
        TaskId id = tasks.catalog.create.execute(TaskDefinition.basic("Original", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        SavedStateHandle handle = new SavedStateHandle();
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        EditorUiState base = editorValue();
        EditorUiState mine = TaskEditorStateReducer.updateTitle(base, "Mein Titel");
        mine = TaskEditorStateReducer.updateNote(mine, "Meine Notiz");
        EditorUiState other = TaskEditorStateReducer.updateTitle(base, "Titel aus der Verwaltung");
        other = TaskEditorStateReducer.updateNote(other, "Vorhandene Notiz");
        other = TaskEditorStateReducer.updateDuration(other, 25);
        tasks.catalog.update.execute(id, other.definition());
        editorViewModel.dispatch(TaskEditorAction.save(mine));
        assertEquals(Set.of(Field.TITLE, Field.NOTE), editorValue().conflict.fields);
        editorViewModel.dispatch(TaskEditorAction.draftChanged(editorValue().withConflict(
                editorValue().conflict.choose(Field.TITLE, false))));
        Bundle reference = new Bundle(handle.<Bundle>get("editor"));
        assertEquals(Set.of("session_id"), reference.keySet());
        editorViewModel.onCleared();
        SavedStateHandle restored = new SavedStateHandle();
        restored.set("editor", reference);
        editorViewModel = newEditorViewModel(restored, new DirectExecutor());
        assertEquals(Boolean.FALSE, editorValue().conflict.choices.get(Field.TITLE));
        assertFalse(editorValue().conflict.complete());
        editorViewModel.dispatch(TaskEditorAction.save(editorValue()));
        assertEquals("Vorhandene Notiz", repository.catalog.findTask(id).note);
        tasks.catalog.update.execute(id, TaskEditorStateReducer.updateNote(other, "Noch neuer").definition());
        editorViewModel.dispatch(TaskEditorAction.save(editorValue().withConflict(
                editorValue().conflict.choose(Field.NOTE, true))));
        assertEquals(Set.of(Field.NOTE), editorValue().conflict.fields);
        assertEquals("Noch neuer", editorValue().conflict.stored.note);
        assertEquals("Meine Notiz", editorValue().conflict.mine.note);
        editorViewModel.dispatch(TaskEditorAction.save(editorValue().withConflict(
                editorValue().conflict.choose(Field.NOTE, true))));
        Task stored = repository.catalog.findTask(id);
        assertEquals("Titel aus der Verwaltung", stored.title);
        assertEquals("Meine Notiz", stored.note);
        assertEquals(Integer.valueOf(25), stored.estimatedMinutes);
        assertFalse(editorValue().open);
    }

    @Test public void editorCanRenameAnExhaustedTaskWithoutResettingItsLimit() {
        TaskDefinition limited = new TaskDefinition("Ein Termin", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES,
                null, null, 1, null, "", List.of());
        TaskId id = tasks.catalog.create.execute(limited);
        tasks.today.materializeDue.execute();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        assertEquals(Integer.valueOf(0), editorValue().remainingCount);
        editorViewModel.dispatch(TaskEditorAction.save(TaskEditorStateReducer.updateTitle(editorValue(), "Umbenannt")));
        assertFalse(editorValue().open);
        Task stored = repository.catalog.findTask(id);
        assertEquals("Umbenannt", stored.title);
        assertEquals(Integer.valueOf(0), stored.remainingCount);
    }

    @Test public void committedUpdateCannotReplaceNewerEditsOrRecreateDeletedTask() {
        TaskId id = tasks.catalog.create.execute(TaskDefinition.basic("Original", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A")));
        var originalHandle = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(originalHandle, worker);
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        worker.runAll();
        EditorUiState first = editorValue().withDraft("Erste Fassung", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "B"));
        editorViewModel.dispatch(TaskEditorAction.save(first));
        Bundle beforeCommit = new Bundle(originalHandle.<Bundle>get("editor"));
        String session = beforeCommit.getString("session_id");
        worker.runAll();
        EditorUiState applied = EditorUiState.edit(tasks.catalog.loadTaskDetails.execute(id));
        assertEquals(List.of("A", "B"), applied.stepStates.stream().map(step -> step.text).toList());
        // Retrying the identical request must keep the database-generated ID of the new B step.
        tasks.catalog.saveTaskConfiguration.updateOnce(session, id, first.baseline.definition(), first.definition());
        assertEquals(applied.baseline, EditorUiState.edit(tasks.catalog.loadTaskDetails.execute(id)).baseline);
        editorViewModel.onCleared();

        var freshHandle = new SavedStateHandle();
        editorViewModel = newEditorViewModel(freshHandle, new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        assertFalse(session.equals(freshHandle.<Bundle>get("editor").getString("session_id")));
        editorViewModel.dispatch(TaskEditorAction.save(editorValue().withDraft("Neue Fassung",
                TaskSlot.EVENING, Recurrence.ONCE, 1, 0, List.of("A!", "B", "C"))));
        EditorUiState newer = EditorUiState.edit(tasks.catalog.loadTaskDetails.execute(id));
        assertEquals("Neue Fassung", newer.title);
        assertEquals(TaskSlot.EVENING, newer.slot);
        assertEquals(List.of("A!", "B", "C"), newer.stepStates.stream().map(step -> step.text).toList());
        assertEquals(applied.stepStates.get(1).id, newer.stepStates.get(1).id);
        editorViewModel.onCleared();

        for (boolean deleted : new boolean[]{false, true}) {
            if (deleted) repository.catalog.deleteTask(id);
            var handle = new SavedStateHandle();
            handle.set("editor", new Bundle(beforeCommit));
            editorViewModel = newEditorViewModel(handle, new DirectExecutor());
            assertFalse(editorValue().open);
            assertNull(editorViewModel.state().getValue().firstRequest());
            tasks.catalog.saveTaskConfiguration.updateOnce(session, id, first.baseline.definition(), first.definition());
            if (deleted) assertNull(tasks.catalog.loadTaskDetails.execute(id));
            else assertEquals(newer.baseline, EditorUiState.edit(tasks.catalog.loadTaskDetails.execute(id)).baseline);
            editorViewModel.onCleared();
            editorViewModel = null;
        }
    }

    @Test public void migratesInlineWizardWithItsOriginalCreationReceipt() {
        var handle = new SavedStateHandle();
        EditorUiState draft = EditorUiState.create().withDraft("Altdaten  ", TaskSlot.MIDDAY,
                Recurrence.DAILY, 2, 0, List.of("Eins", "Zwei")).withPage(EditorUiState.Page.STEPS, true);
        Bundle old = draft.toBundle();
        old.putString("creation_request", "legacy-request");
        handle.set("editor", old);
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());

        assertEquals(draft.title, editorValue().title);
        assertEquals(draft.page, editorValue().page);
        Bundle reference = handle.get("editor");
        assertEquals(Set.of("session_id", "creation_request"), reference.keySet());
        assertEquals("legacy-request", reference.getString("creation_request"));
        editorViewModel.onCleared();
        java.io.File file = new java.io.File(sessionDirectory(), reference.getString("session_id"));
        assertTrue(file.isFile());
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        assertTrue(editorValue().dirty);
        editorViewModel.dispatch(TaskEditorAction.save(editorValue()));
        assertTrue(tasks.catalog.saveTaskConfiguration.alreadyCreated("legacy-request"));
        assertFalse(file.exists());
    }

    @Test public void unreadableSessionPreservesItsReferenceAndReportsAnError() throws Exception {
        for (boolean missing : new boolean[]{true, false}) {
            SavedStateHandle handle = new SavedStateHandle();
            editorViewModel = newEditorViewModel(handle, new DirectExecutor());
            editorViewModel.dispatch(TaskEditorAction.openNew());
            Bundle reference = handle.get("editor");
            editorViewModel.onCleared();
            var file = new java.io.File(sessionDirectory(), reference.getString("session_id")).toPath();
            if (missing) java.nio.file.Files.delete(file);
            else java.nio.file.Files.write(file, new byte[]{1, 2, 3});
            editorViewModel = newEditorViewModel(handle, new DirectExecutor());

            assertFalse(editorValue().open);
            assertEquals(context.getString(R.string.error_editor_session_restore),
                    editorViewModel.state().getValue().firstRequest().message);
            assertEquals(reference.getString("session_id"), handle.<Bundle>get("editor").getString("session_id"));
            if (!missing) org.junit.Assert.assertArrayEquals(new byte[]{1, 2, 3}, java.nio.file.Files.readAllBytes(file));
            assertTrue(repository.catalog.allTasks().isEmpty());
            editorViewModel.onCleared();
            editorViewModel = null;
        }
    }

    @Test public void failedDraftCheckpointKeepsTheDraftAndBlocksCreationUntilRetry() throws Exception {
        java.io.File root = java.io.File.createTempFile("editor-storage", ".tmp", context.getCacheDir());
        editorViewModel = new TaskEditorViewModel(tasks.catalog, tasks.flows, tasks.today, clock, logger,
                new AndroidUiTextProvider(context), new SavedStateHandle(), new DirectExecutor(), null, root);
        EditorUiState draft = EditorUiState.create().withDraft("Speicherfehler", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt"));

        editorViewModel.dispatch(TaskEditorAction.save(draft));
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertEquals(draft.title, editorValue().title);
        assertFalse(editorValue().storageError.isEmpty());
        assertTrue(root.delete());
        editorViewModel.dispatch(TaskEditorAction.save(editorValue()));

        assertFalse(editorValue().open);
        assertEquals(1, repository.catalog.allTasks().size());
    }

    @Test public void editorErrorRequestSurvivesProcessStateUntilAcknowledged() {
        SavedStateHandle handle = new SavedStateHandle();
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());

        editorViewModel.dispatch(TaskEditorAction.open("missing-editor"));

        TaskEditorRequest pending = editorViewModel.state().getValue().firstRequest();
        assertNotNull(pending);
        editorViewModel.onCleared();
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        assertEquals(pending.id, editorViewModel.state().getValue().firstRequest().id);

        editorViewModel.dispatch(TaskEditorAction.acknowledgeRequest(pending.id));

        assertNull(editorViewModel.state().getValue().firstRequest());
        assertFalse(editorValue().open);
    }

    @Test public void repetitionDraftsStayLocalUntilSubmissionPersistsThem() {
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());
        TaskDefinition definition = new TaskDefinition("Gym", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.singletonList(
                        de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Kniebeugen", 0,
                                StepAmount.setsReps(3, 12), "")));
        tasks.catalog.create.execute(definition);
        refreshDatabase();
        viewModel.dispatch(TodayAction.selectTask(value().today().openTasks.get(0).row.actionTarget));
        String stepId = value().today().focus.steps.get(0).id;

        viewModel.dispatch(TodayAction.adjustRepetition(stepId, 1));
        viewModel.dispatch(TodayAction.adjustRepetition(stepId, 1));

        assertEquals(14, value().repetitionInput.value);
        assertTrue(repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions()
                .isEmpty());

        viewModel.dispatch(TodayAction.submitRepetition(stepId));

        assertNull(value().repetitionInput.stepId);
        assertEquals(Collections.singletonList(14),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
    }

    @Test public void todayMenuRequestRestoresAndTransitionsAtomically() {
        SavedStateHandle handle = new SavedStateHandle();
        viewModel = newViewModel(handle, new DirectExecutor());
        TaskActionTarget target = TaskActionTarget.of("menu-task",
                TodayItemTarget.occurrence("menu-occurrence"),
                "Menüaufgabe", TaskSlot.MIDDAY, false, false);

        viewModel.dispatch(TodayAction.openTaskMenu(target));
        viewModel.dispatch(TodayAction.openTaskMenu(target));

        assertEquals(1, value().requests.size());
        TodayRequest menu = value().firstRequest();
        assertNotNull(menu);
        assertEquals(TodayRequest.Kind.TASK_MENU, menu.kind);
        viewModel.onCleared();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals(menu.id, value().firstRequest().id);

        viewModel.dispatch(TodayAction.requestDeleteTask(menu.id));

        assertEquals(1, value().requests.size());
        TodayRequest confirmation = value().firstRequest();
        assertEquals(TodayRequest.Kind.CONFIRM_DELETE, confirmation.kind);
        assertFalse(menu.id.equals(confirmation.id));
        assertNull(value().request(menu.id));
        viewModel.dispatch(TodayAction.acknowledgeRequest(menu.id));
        assertEquals(confirmation.id, value().firstRequest().id);
        viewModel.onCleared();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals(confirmation.id, value().firstRequest().id);

        viewModel.dispatch(TodayAction.acknowledgeRequest(confirmation.id));

        assertNull(value().firstRequest());
    }

    @Test public void displayPreferencesReprojectDashboardWithoutReloadingContent() {
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());

        calendarInvalidations.materializeExternalChange();
        TodayUiModel dashboardBefore = value().today();

        preferences.setFocusStepLimit(FocusStepLimit.THREE);

        assertEquals(FocusStepLimit.THREE, value().focusStepLimit);
        assertSame(dashboardBefore, value().today());

        preferences.setThemeMode(UiThemeMode.DARK);
        assertSame(dashboardBefore, value().today());
    }

    @Test public void todayRefreshDoesNotExecuteTheManagementCatalogQuery() {
        viewModel = newViewModel(new SavedStateHandle());
        databaseQueries.clear();

        calendarInvalidations.materializeExternalChange();

        long unfilteredTaskInventoryReads = databaseQueries.stream()
                .map(value -> value.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(value -> value.equals("select * from tasks"))
                .count();
        assertEquals("Calendar changes reuse the existing task dashboard",
                0L, unfilteredTaskInventoryReads);
    }

    @Test public void managementCatalogSkipsAnUnrelatedRoomWriteAndReloadsChangedTasks() {
        TaskManagementViewModel management = newTaskManagementViewModel(new SavedStateHandle());
        try {
            databaseQueries.clear();
            database.today().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(20));
            refreshDatabase();
            assertFalse(databaseQueries.stream().anyMatch(sql -> sql.trim().equalsIgnoreCase("select * from tasks")));

            tasks.catalog.create.execute(TaskDefinition.basic("Neue Aufgabe", TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, Collections.emptyList()));
            refreshDatabase();
            assertTrue(management.state().getValue().content.tasks.stream()
                    .anyMatch(item -> "Neue Aufgabe".equals(item.task.title)));
        } finally {
            management.onCleared();
        }
    }

    @Test public void todayReorderUsesOneRoomDrivenDashboardReadAndSkipsCalendar() {
        AtomicInteger calendarLoads = new AtomicInteger();
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor(),
                calendarLoads);
        tasks.catalog.create.execute(new TaskDefinition("Reihenfolge", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", java.util.Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "A", 0, StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 1, "B", 0, StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 2, "C", 0, StepAmount.none(), ""))));
        refreshDatabase();
        viewModel.dispatch(TodayAction.selectTask(value().today().openTasks.get(0).row.actionTarget));
        List<de.thonktank.autosecretary.presentation.today.FocusStepUiModel> steps =
                value().today().focus.steps;
        String first = steps.get(0).id;
        List<String> canonical = steps.stream().map(step -> step.id)
                .collect(java.util.stream.Collectors.toList());
        List<String> preview = new ArrayList<>(canonical);
        preview.remove(first);
        preview.add(first);
        databaseQueries.clear();
        calendarLoads.set(0);

        viewModel.dispatch(TodayAction.beginReorder(first, canonical));
        viewModel.dispatch(TodayAction.previewReorder(first, preview));
        viewModel.dispatch(TodayAction.dropReorder(first, null));

        assertEquals(0, calendarLoads.get());
        assertEquals(first, value().today().focus.steps.get(2).id);
        long dashboardReads = databaseQueries.stream()
                .map(sql -> sql.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(sql -> sql.equals("select * from tasks"))
                .count();
        assertEquals(1L, dashboardReads);
    }

    @Test public void completionReloadsOnlyTodayAndPreservesSiblingPresentationState() {
        AtomicInteger calendarLoads = new AtomicInteger();
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor(), calendarLoads);
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        tasks.catalog.create.execute(TaskDefinition.basic("Abschließen", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        refreshDatabase();
        editorViewModel.dispatch(TaskEditorAction.openNew());
        preferences.setFocusStepLimit(FocusStepLimit.THREE);
        EditorUiState editorBefore = editorValue();
        viewModel.dispatch(TodayAction.selectTask(value().today().openTasks.get(0).row.actionTarget));
        String occurrenceId = value().today().focus.itemId();
        calendarLoads.set(0);

        viewModel.dispatch(TodayAction.completeOccurrence(occurrenceId));

        assertEquals(0, calendarLoads.get());
        assertSame(editorBefore, editorValue());
        assertEquals(FocusStepLimit.THREE, value().focusStepLimit);
        assertTrue(value().today().completedToday.stream()
                .anyMatch(done -> done.occurrenceId.equals(occurrenceId)));
        RewardEffect reward = value().rewards.first();
        assertNotNull(reward);
        viewModel.dispatch(TodayAction.openTaskMenu(TaskActionTarget.of(
                "parallel-task", TodayItemTarget.occurrence("parallel-occurrence"), "Parallel",
                TaskSlot.MIDDAY, false, false)));
        TodayUiModel afterCompletion = value().today();
        String requestId = value().firstRequest().id;

        viewModel.dispatch(TodayAction.acknowledgeReward(reward.id));

        assertNull(value().rewards.first());
        assertSame(afterCompletion, value().today());
        assertEquals(requestId, value().firstRequest().id);
    }

    @Test public void managementViewModelOwnsCatalogAndRestoresOnlyThroughSavedStateAdapter() {
        SavedStateHandle handle = new SavedStateHandle();
        TaskManagementViewModel management = newTaskManagementViewModel(handle);

        management.dispatch(TaskManagementAction.queryChanged("Gym"));
        management.dispatch(TaskManagementAction.statusChanged(TaskListFilter.Status.ALL));
        management.dispatch(TaskManagementAction.slotsChanged(
                java.util.EnumSet.of(TaskSlot.EVENING)));
        management.dispatch(TaskManagementAction.recurrencesChanged(
                java.util.EnumSet.of(Recurrence.WEEKDAYS)));
        management.dispatch(TaskManagementAction.weekdayChanged(4));
        management.dispatch(TaskManagementAction.modeChanged(TaskManagementUiState.Mode.SORT));
        String cardKey = TaskListCatalog.cardKey("rotation-task", TaskSlot.MORNING);
        management.dispatch(TaskManagementAction.cardToggled(cardKey));

        android.os.Bundle stored = handle.get("all_tasks_filter");
        TaskManagementPresentationState restored = new TaskManagementSavedStateAdapter().decode(stored);
        var filters = TaskListSavedControls.filter(handle.get("task_list_controls"));
        assertEquals("Gym", filters.query);
        assertEquals(TaskListFilter.Status.ACTIVE, filters.status);
        assertEquals(java.util.EnumSet.of(TaskSlot.EVENING), filters.slots);
        assertEquals(java.util.EnumSet.of(Recurrence.WEEKDAYS), filters.recurrences);
        assertEquals(4, filters.weekday);
        assertEquals(TaskManagementUiState.Mode.SORT, restored.mode);
        assertTrue(restored.expandedCardKeys.contains(cardKey));
        assertNotNull(management.state().getValue());
        management.onCleared();

        TaskManagementViewModel afterRotation = newTaskManagementViewModel(handle);
        assertEquals("Gym", afterRotation.state().getValue().content.query);
        assertEquals(TaskManagementUiState.Mode.SORT, afterRotation.state().getValue().content.mode);
        assertTrue(afterRotation.state().getValue().content.expandedCardKeys.contains(cardKey));
        afterRotation.onCleared();
    }

    @Test public void managementCommandIsReprojectedThroughRoomWithoutABrokerSignal() {
        tasks.catalog.create.execute(TaskDefinition.basic("Sortieren", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        de.thonktank.autosecretary.domain.model.Task task = repository.catalog.allTasks().get(0);
        String entryId = repository.catalog.scheduleEntries(task.id).get(0).id;
        TaskManagementViewModel management = newTaskManagementViewModel(new SavedStateHandle());

        management.dispatch(TaskManagementAction.scheduleMoved(new ScheduleMoveRequest(
                ScheduleEntryId.of(entryId), TaskSlot.EVENING, java.util.Optional.empty())));

        assertEquals(TaskSlot.EVENING, repository.catalog.scheduleEntries(task.id).get(0).slot);
        assertEquals(TaskSlot.EVENING,
                management.state().getValue().content.schedule.get(0).slot);
        management.onCleared();
    }

    @Test public void restoredAllSelectionWaitsForScopeAndLoadedExecutionsInEitherOrder() {
        var task = tasks.catalog.create.execute(TaskDefinition.basic("Später", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String id = repository.today.openOccurrence(task).id;
        repository.placements.setTodayHidden(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.OCCURRENCE,
                id, TODAY, true);
        String key = "OCCURRENCE:" + id;
        for (boolean scopeFirst : List.of(true, false)) {
            SavedStateHandle handle = new SavedStateHandle();
            handle.set("today_selected_item", key);
            ManualExecutor worker = new ManualExecutor();
            viewModel = newViewModel(handle, worker);
            if (scopeFirst) viewModel.taskList.showAll(true);
            worker.runAll();
            if (!scopeFirst) viewModel.taskList.showAll(true);
            assertEquals(key, handle.get("today_selected_item"));
            assertTrue(value().today().openTasks.isEmpty());
            assertEquals(key, value().today().focus.actionTarget.item.key());
            viewModel.onCleared();
            viewModel = null;
        }
        SavedStateHandle missing = new SavedStateHandle();
        missing.set("today_selected_item", "OCCURRENCE:removed");
        viewModel = newViewModel(missing);
        viewModel.taskList.showAll(true);
        assertNull(missing.get("today_selected_item"));
    }

    @Test public void taskRowDropUsesExecutionKeysForDayOrderAndDefinitionIdsForPriority() {
        var first = tasks.catalog.create.execute(TaskDefinition.basic("Erste", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        var second = tasks.catalog.create.execute(TaskDefinition.basic("Zweite", TaskSlot.EVENING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String firstKey = "OCCURRENCE:" + repository.today.openOccurrence(first).id;
        String secondKey = "OCCURRENCE:" + repository.today.openOccurrence(second).id;
        viewModel = newViewModel(new SavedStateHandle());
        var catalog = TaskManagementUiState.from(tasks.catalog.loadTaskCatalog.execute(),
                TaskManagementPresentationState.defaults());
        var rows = TaskListProjection.rows(value().today(), catalog.listCatalog, false, false);
        var source = rows.stream().filter(r -> firstKey.equals(TaskListDrop.rowKey(r))).findFirst().orElseThrow();
        var target = rows.stream().filter(r -> secondKey.equals(TaskListDrop.rowKey(r))).findFirst().orElseThrow();
        var day = new java.util.ArrayList<TodayAction>();
        var priority = new java.util.ArrayList<TaskManagementAction>();
        assertTrue(TaskListDrop.movable(source, java.util.Set.of(firstKey), false));
        assertFalse(TaskListDrop.movable(target, java.util.Set.of(firstKey), false));
        assertTrue(TaskListDrop.compatible(source, target, true));
        assertEquals(firstKey, TaskListDrop.group(source, false));
        assertEquals(first.value, TaskListDrop.group(source, true));
        TaskListDrop.commit(source, target, true, false, day::add, priority::add);
        TaskListDrop.commit(source, target, false, true, day::add, priority::add);
        assertEquals(1, day.size());
        assertEquals(firstKey, day.get(0).id);
        assertEquals(secondKey, day.get(0).relatedId);
        assertEquals(1, day.get(0).value);
        assertEquals(1, priority.size());
        var move = (TaskManagementAction.ReorderPriority) priority.get(0);
        assertEquals(first, move.source);
        assertEquals(second, move.target);
        assertFalse(move.after);
    }

    @Test public void chatRevealsTheExactHiddenExecutionAndPreservesVisibleFilters() {
        var task = tasks.catalog.create.execute(TaskDefinition.basic("Später", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String id = repository.today.openOccurrence(task).id;
        repository.placements.setTodayHidden(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.OCCURRENCE,
                id, TODAY, true);
        SavedStateHandle handle = new SavedStateHandle();
        viewModel = newViewModel(handle);
        TaskListStateOwner list = viewModel.taskList;
        TaskManagementViewModel management = newTaskManagementViewModel(new SavedStateHandle(), dest -> { }, list);
        try {
            list.restoreScope(NavigationDestination.TODAY);
            list.setControls(TaskListFilter.defaults().withQuery("verborgen"), false);
            var catalog = management.state().getValue().content.listCatalog;
            assertNull(list.openExecution("FLOW_TASK_SHEET:" + id, catalog));
            assertEquals("verborgen", management.state().getValue().content.query);

            String key = "OCCURRENCE:" + id;
            assertEquals(NavigationDestination.ALL_TASKS, list.openExecution(key, catalog));
            assertEquals(key, value().today().focus.actionTarget.item.key());
            assertEquals("", management.state().getValue().content.query);
            assertEquals(Boolean.FALSE, management.state().getValue().content.presentation.priorityOrder);

            list.setControls(TaskListFilter.defaults().withQuery("Später"), false);
            assertEquals(NavigationDestination.ALL_TASKS,
                    list.openExecution(key, management.state().getValue().content.listCatalog));
            assertEquals("Später", management.state().getValue().content.query);
            assertEquals(key, value().today().focus.actionTarget.item.key());
            assertEquals(Boolean.TRUE, handle.get("task_list_scope_all"));
        } finally {
            management.onCleared();
        }
    }

    @Test public void managementRequestSurvivesRecreationUntilExplicitConfirmation() {
        tasks.catalog.create.execute(TaskDefinition.basic("Löschen", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        Task task = repository.catalog.allTasks().get(0);
        SavedStateHandle handle = new SavedStateHandle();
        TaskManagementViewModel management = newTaskManagementViewModel(handle);

        management.dispatch(TaskManagementAction.deleteRequested(task.id, task.title));

        TaskManagementRequest pending = management.state().getValue().firstRequest();
        assertNotNull(pending);
        assertEquals(TaskManagementRequest.Kind.CONFIRM_DELETE, pending.kind);
        assertNotNull(handle.get("all_tasks_requests"));
        handle.set("all_tasks_request_sequence", 0L);
        management.onCleared();

        TaskManagementViewModel recreated = newTaskManagementViewModel(handle);
        TaskManagementRequest restored = recreated.state().getValue().firstRequest();
        assertNotNull(restored);
        assertEquals(pending.id, restored.id);
        assertEquals(task.id, restored.taskId);

        java.util.List<AppDestination> destinations = new java.util.ArrayList<>();
        recreated.onCleared();
        recreated = newTaskManagementViewModel(handle, destinations::add);
        recreated.dispatch(TaskManagementAction.editTask(task.id));
        assertEquals(1, destinations.size());
        assertEquals(1, recreated.state().getValue().requests.size());

        recreated.dispatch(TaskManagementAction.confirmDelete(restored.id));

        assertNull(recreated.state().getValue().firstRequest());
        assertTrue(repository.catalog.allTasks().stream().noneMatch(value -> value.id.equals(task.id)));
        recreated.onCleared();
    }

    @Test public void managementNavigationUsesAppBoundaryWithoutPollutingScreenState() {
        java.util.List<AppDestination> destinations = new java.util.ArrayList<>();
        TaskManagementViewModel management = newTaskManagementViewModel(
                new SavedStateHandle(), destinations::add);
        TaskManagementUiState content = management.state().getValue().content;

        management.dispatch(TaskManagementAction.editTask(TaskId.of("request-task")));
        management.dispatch(TaskManagementAction.editStep(TaskId.of("request-task"),
                TaskStepId.of("request-step")));
        management.dispatch(TaskManagementAction.addStep(TaskId.of("request-task")));

        assertEquals(3, destinations.size());
        AppDestination.TaskEditor target = (AppDestination.TaskEditor) destinations.get(0);
        assertEquals(TaskId.of("request-task"), target.taskId);
        assertNull(target.stepId);
        assertFalse(target.addStep);
        AppDestination.TaskEditor step = (AppDestination.TaskEditor) destinations.get(1);
        assertEquals("request-step", step.stepId.value);
        assertFalse(step.addStep);
        AppDestination.TaskEditor add = (AppDestination.TaskEditor) destinations.get(2);
        assertNull(add.stepId);
        assertTrue(add.addStep);
        assertNull(management.state().getValue().firstRequest());
        assertSame(content, management.state().getValue().content);
        management.onCleared();
    }

    @Test public void appNavigatorPreparesHeaderMotionBeforeOpenAndProtectsAnOpenDraft() {
        AtomicInteger entrances = new AtomicInteger();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        TaskEditorNavigator navigator = new TaskEditorNavigator(
                editorViewModel, entrances::incrementAndGet);

        navigator.navigate(AppDestination.newTaskFromHeader());

        assertEquals(1, entrances.get());
        EditorUiState opened = editorValue();
        assertTrue(opened.open);

        navigator.navigate(AppDestination.newTask());

        assertSame(opened, editorValue());
        assertEquals(1, entrances.get());
    }

    @SuppressWarnings("deprecation")
    @Test public void oneRoomWriteReprojectsDashboardAndCatalogWithoutCrossSignals() {
        viewModel = newViewModel(new SavedStateHandle());
        TaskManagementViewModel management = newTaskManagementViewModel(new SavedStateHandle());

        tasks.catalog.create.execute(TaskDefinition.basic("Gemeinsame Wahrheit", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        refreshDatabase();

        assertTrue((value().today().focus != null
                        && "Gemeinsame Wahrheit".equals(value().today().focus.title()))
                || value().today().timeline.stream().anyMatch(item -> item.task != null
                        && "Gemeinsame Wahrheit".equals(item.task.title)));
        assertTrue(management.state().getValue().content.tasks.stream()
                .anyMatch(item -> "Gemeinsame Wahrheit".equals(item.task.title)));
        management.onCleared();
    }

    private TodayViewModel newViewModel(SavedStateHandle handle) {
        return newViewModel(handle, new DirectExecutor());
    }

    private TodayViewModel newViewModel(SavedStateHandle handle,
                                       AbstractExecutorService worker) {
        return newViewModel(handle, worker, new AtomicInteger());
    }

    private TodayViewModel newViewModel(SavedStateHandle handle,
                                       AbstractExecutorService worker,
                                       AtomicInteger calendarLoads) {
        CalendarDataSource calendar = new CalendarDataSource() {
            @Override public CalendarResult loadToday() {
                calendarLoads.incrementAndGet();
                return new CalendarResult.Success(DashboardFixtures.calendarEvents());
            }

            @Override public Subscription observeChanges(Runnable observer) {
                return () -> { };
            }
        };
        if (invalidationSource != null) invalidationSource.close();
        calendarInvalidations = new CalendarInvalidationSource(calendar);
        clockInvalidations = newClockInvalidations();
        invalidationSource = new PresentationInvalidationSource(
                new DatabaseInvalidationSource(database), calendarInvalidations,
                new PreferenceInvalidationSource(preferences),
                clockInvalidations, Runnable::run);
        return new TodayViewModel(tasks.today, tasks.catalog, presenter, calendar,
                preferences, clock, logger,
                new AndroidUiTextProvider(context), invalidationSource, handle, worker,
                Runnable::run);
    }

    private TaskManagementViewModel newTaskManagementViewModel(SavedStateHandle handle) {
        return newTaskManagementViewModel(handle, destination -> { });
    }

    private AppShellViewModel newShellViewModel(SavedStateHandle handle) {
        if (invalidationSource == null)
            throw new IllegalStateException("Today invalidation source must exist first");
        return new AppShellViewModel(new AppAppearance(preferences, clock,
                new SystemZoneIdProvider(), invalidationSource), logger, handle, new DirectExecutor(), Runnable::run);
    }

    private TaskManagementViewModel newTaskManagementViewModel(SavedStateHandle handle,
                                                    AppNavigator navigator) {
        return newTaskManagementViewModel(handle, navigator, new TaskListStateOwner(handle, ignored -> { }));
    }

    private TaskManagementViewModel newTaskManagementViewModel(SavedStateHandle handle,
                                                              AppNavigator navigator, TaskListStateOwner list) {
        if (invalidationSource == null) {
            CalendarDataSource calendar = new CalendarDataSource() {
                @Override public CalendarResult loadToday() {
                    return new CalendarResult.Success(Collections.emptyList());
                }
                @Override public Subscription observeChanges(Runnable observer) {
                    return () -> { };
                }
            };
            calendarInvalidations = new CalendarInvalidationSource(calendar);
            clockInvalidations = newClockInvalidations();
            invalidationSource = new PresentationInvalidationSource(
                    new DatabaseInvalidationSource(database), calendarInvalidations,
                    new PreferenceInvalidationSource(preferences),
                    clockInvalidations, Runnable::run);
        }
        return new TaskManagementViewModel(tasks.catalog.loadTaskCatalog, tasks.catalog.update, tasks.catalog.moveScheduleEntry,
                tasks.catalog.moveTaskStep, tasks.catalog.swapTaskSteps, tasks.catalog.delete,
                new AndroidUiTextProvider(context), handle, new DirectExecutor(),
                invalidationSource, Runnable::run, navigator, list);
    }

    private TaskEditorViewModel newEditorViewModel(SavedStateHandle handle,
                                                    AbstractExecutorService worker) {
        return new TaskEditorViewModel(tasks.catalog, tasks.flows, tasks.today, clock, logger,
                new AndroidUiTextProvider(context), handle, worker, null, sessionDirectory());
    }

    private java.io.File sessionDirectory() {
        return new java.io.File(context.getNoBackupFilesDir(), "task-editor");
    }

    private ClockInvalidationSource newClockInvalidations() {
        return new ClockInvalidationSource(clock, new SystemZoneIdProvider(), observer -> {
            clockTick = observer;
            return () -> {
                if (clockTick == observer) clockTick = null;
            };
        });
    }



    private void refreshDatabase() {
        database.getInvalidationTracker().refreshVersionsSync();
    }

    private StepEditDraft stepDraft() {
        return viewModel.state().getValue().stepDialog instanceof StepEditDraft
                ? (StepEditDraft) viewModel.state().getValue().stepDialog : null;
    }

    private StepNoteDraft noteDraft() {
        return viewModel.state().getValue().stepDialog instanceof StepNoteDraft
                ? (StepNoteDraft) viewModel.state().getValue().stepDialog : null;
    }

    private TodayScreenState value() {
        return viewModel.state().getValue();
    }

    private EditorUiState editorValue() {
        return editorViewModel.state().getValue().content;
    }

    private static class DirectExecutor extends AbstractExecutorService {
        private boolean shutdown;
        @Override public void shutdown() { shutdown = true; }
        @Override public List<Runnable> shutdownNow() {
            shutdown = true;
            return Collections.emptyList();
        }
        @Override public boolean isShutdown() { return shutdown; }
        @Override public boolean isTerminated() { return shutdown; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) {
            return shutdown;
        }
        @Override public void execute(Runnable command) {
            if (shutdown) throw new IllegalStateException("Executor is shut down");
            command.run();
        }
    }

    private static final class ManualExecutor extends DirectExecutor {
        private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
        @Override public void execute(Runnable command) { pending.add(command); }
        void runNext() { pending.remove().run(); }
        void runAll() {
            int remaining = 100;
            while (!pending.isEmpty() && remaining-- > 0) pending.remove().run();
            if (!pending.isEmpty()) throw new AssertionError("Executor did not become idle");
        }
        int pendingCount() { return pending.size(); }
    }

    private static final class RecordingLifecycleOwner implements LifecycleOwner {
        private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);

        RecordingLifecycleOwner() {
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START);
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
        }

        @Override public Lifecycle getLifecycle() { return lifecycle; }

        void destroy() { lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY); }
    }

    private static final class FixedClock implements Clock {
        private LocalTime time = LocalTime.of(10, 15);

        @Override public LocalDate today() { return TODAY; }
        @Override public LocalTime time() { return time; }

        void setTime(LocalTime value) { time = value; }
    }

    private static final class RecordingLogger implements AppLogger {
        @Override public void info(String tag, String message) { }
        @Override public void error(String tag, String message, Throwable error) { }
    }
}
