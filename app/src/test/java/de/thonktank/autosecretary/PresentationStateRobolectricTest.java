package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.domain.model.XpProgress;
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

import android.content.Context;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Lifecycle;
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
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field;
import de.thonktank.autosecretary.editor.TaskEditorStateReducer;
import de.thonktank.autosecretary.editor.EditorStepChange;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.DashboardTexts;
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
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.time.LocalDate;
import java.lang.reflect.Method;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
    private RuntimeException nextRewardFailure;
    private TodayViewModel viewModel;
    private TaskEditorViewModel editorViewModel;
    private PresentationInvalidationSource invalidationSource;
    private CalendarInvalidationSource calendarInvalidations;
    private ClockInvalidationSource clockInvalidations;
    private Runnable clockTick;
    private final RoomTrace trace = RoomTrace.allThreads();

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteSharedPreferences("forest_ui");
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .setQueryCallback(trace, Runnable::run)
                .build();
        repository = new RoomRepositoryFixture(database);
        IdGenerator idGenerator = () -> "presentation-" + ids.incrementAndGet();
        tasks = new ApplicationUseCaseComposition(database, clock,
                idGenerator,
                () -> {
                    RuntimeException failure = nextRewardFailure;
                    nextRewardFailure = null;
                    if (failure != null) throw failure;
                    return de.thonktank.autosecretary.domain.model.ComboPolicy.defaults();
                });
        presenter = new DashboardPresenter(tasks.today.loadDashboard,
                DashboardTexts.projection(new AndroidUiTextProvider(context)), tasks.currentDay(() -> { }));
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
        viewModel.dispatch(new TodayAction.EditStep(stepId));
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
        viewModel.dispatch(new TodayAction.EditStep(stepId));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().id, stepDraft().step.id, EditorStepChange.note("42 kg")); viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertEquals("42 kg", tasks.today.editStepNote.load(stepId).note);
        String templateId = repository.steps.findOccurrenceStep(stepId).sourceTemplateId;
        assertEquals("42 kg", repository.findTemplate(templateId).note);
        viewModel.dispatch(new TodayAction.EditStep(stepId));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().id, stepDraft().step.id, EditorStepChange.note("")); viewModel.saveStepDialog();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("", repository.findTemplate(templateId).note);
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
        viewModel.dispatch(new TodayAction.EditStep(id));
        viewModel.dispatch(new TodayAction.EditStep("missing"));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertEquals(id, stepDraft().id);
        assertNull(value().firstRequest());

        viewModel.cancelStepDialog();
        viewModel.dispatch(new TodayAction.EditStep("missing"));
        worker.runAll(); // An error is now waiting for delivery on the main thread.
        viewModel.cancelStepDialog();
        viewModel.dispatch(new TodayAction.EditStep(id));
        viewModel.dispatch(new TodayAction.EditStep("also missing"));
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
        viewModel.dispatch(new TodayAction.EditStep(id));
        worker.runAll(); // Main-thread delivery is still queued.
        viewModel.setStepDialogsAvailable(false);
        viewModel.dispatch(new TodayAction.EditStep("missing"));
        viewModel.setStepDialogsAvailable(true);
        ShadowLooper.idleMainLooper();
        worker.runAll();
        ShadowLooper.idleMainLooper();
        assertNull(value().stepDialog);
        assertNull(value().firstRequest());

        viewModel.dispatch(new TodayAction.EditStep(id));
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
        viewModel.dispatch(new TodayAction.EditStep(id));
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
        viewModel.dispatch(new TodayAction.EditStep(id));
        worker.runAll();
        ShadowLooper.idleMainLooper();
        viewModel.changeStepEdit(stepDraft().id, stepDraft().step.id, EditorStepChange.title("Entwurf"));
        database.stepTemplates().deleteTemplate(repository.steps.findOccurrenceStep(id).sourceTemplateId);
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
        viewModel.dispatch(new TodayAction.EditStep(id));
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
                () -> viewModel.dispatch(new TodayAction.EditStep(id)), null);
        new Thread(dispatch).start();
        dispatch.get(5, TimeUnit.SECONDS);
    }

    private String noteStep() {
        tasks.catalog.definitions.create(new TaskDefinition("Notiz", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, 1, de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.singletonList(
                        de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0,
                                "Rudern", 0, de.thonktank.autosecretary.domain.model.StepAmount.setsReps(3, 12), "40 kg"))));
        tasks.today.materializeDue.execute();
        return repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).get(0).id;
    }

    private String orphanNoteStep() {
        String id = noteStep();
        database.stepTemplates().deleteTemplate(repository.steps.findOccurrenceStep(id).sourceTemplateId);
        return id;
    }

    @Test public void composerMergesCalendarAndTasksOutsideTheActivity() {
        TodayUiModel model = DashboardFixtures.fullDashboard().withCalendar(DashboardFixtures.calendarEvents());

        var rows = TaskListProjection.rows(model, TaskListCatalog.empty(), false);
        assertEquals(6, rows.size());
        assertEquals("Urlaub", ((TaskListProjection.Calendar) rows.get(0)).event.title);
        assertTrue(model.openTasks.stream().noneMatch(item -> model.completedToday.stream()
                .anyMatch(done -> done.occurrenceId.equals(item.row.itemId))));
        assertEquals(1, model.completedToday.size());
        assertEquals("occurrence-done", model.completedToday.get(0).occurrenceId);
        assertEquals("steps", model.focus.taskId());
    }

    @Test public void presentationCollectionsCannotBeMutated() {
        TodayUiModel model = DashboardFixtures.fullDashboard().withCalendar(DashboardFixtures.calendarEvents());
        try {
            model.completedToday.clear();
            fail("completed history must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertFalse(model.completedToday.isEmpty());
        }
        try {
            model.calendar.clear();
            fail("calendar must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertFalse(model.calendar.isEmpty());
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
        repository.stepTemplates.insertTemplates(java.util.Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.template(
                        "ongoing-a", migratedId, 0, "A"),
                de.thonktank.autosecretary.testing.StepTestFixtures.template(
                        "ongoing-b", migratedId, 1, "B")));
        repository.catalog.insertScheduleEntries(Collections.singletonList(
                new de.thonktank.autosecretary.domain.model.TaskScheduleEntry(
                        "ongoing-schedule", migratedId, TaskSlot.EVENING, 1_024L)));
        String taskId = repository.catalog.allTasks().get(0).id.value;

        AppShellViewModel shell = newShellViewModel(shellHandle);
        shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.OPTIONS));
        editorViewModel.dispatch(TaskEditorAction.open(taskId));
        assertTrue(editorValue().open && !editorValue().loading);
        assertEquals("Bearbeitbar", editorValue().draft.title);
        assertEquals(4, editorValue().draft.intervalDays);
        assertEquals(2, editorValue().draft.steps.size());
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

        createEditorDraft("Einmal");
        editorInput(TaskEditorAction.recurrence(Recurrence.ONCE));
        java.util.function.Consumer<TaskEditorAction> input = editorCallback();
        input.accept(TaskEditorAction.save());
        input.accept(TaskEditorAction.save());

        worker.runAll();
        assertFalse(editorValue().saving);
        assertEquals(1, repository.catalog.allTasks().size());
    }

    @Test public void oneRenderedCallbackCombinesFieldChangesAndSavesTheCurrentOwner() {
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);
        editorViewModel.dispatch(TaskEditorAction.openNew());
        java.util.function.Consumer<TaskEditorAction> input = editorCallback();

        // The visible view has not rebound between these inputs and the Save click.
        input.accept(TaskEditorAction.title("Aktueller Titel"));
        input.accept(TaskEditorAction.note("Aktuelle Notiz"));
        input.accept(TaskEditorAction.save());
        input.accept(TaskEditorAction.title("Zu spät während des Speicherns"));
        input.accept(TaskEditorAction.save());
        worker.runAll();

        assertEquals(1, repository.catalog.allTasks().size());
        Task stored = repository.catalog.allTasks().get(0);
        assertEquals("Aktueller Titel", stored.title);
        assertEquals("Aktuelle Notiz", stored.note);
        assertFalse(editorValue().open);
    }

    @Test public void oldPickerCallbackCannotReopenOrOverwriteAnotherNewTaskSession() {
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        createEditorDraft("Erster Entwurf");
        java.util.function.Consumer<TaskEditorAction> oldPicker = editorCallback();
        assertNull(editorValue().taskId);
        editorInput(TaskEditorAction.requestClose());
        editorInput(TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DISCARD));
        oldPicker.accept(TaskEditorAction.title("Verspätet nach Schließen"));
        assertFalse(editorValue().open);

        createEditorDraft("Zweiter Entwurf");
        editorInput(TaskEditorAction.recurrence(Recurrence.ONCE));
        EditorUiState current = editorValue();
        assertNull(current.taskId);
        oldPicker.accept(TaskEditorAction.deadline(TODAY.plusDays(2)));
        oldPicker.accept(TaskEditorAction.title("Verspätete Eingabe"));
        oldPicker.accept(TaskEditorAction.requestClose());
        oldPicker.accept(TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DISCARD));
        oldPicker.accept(TaskEditorAction.save());

        assertSame(current, editorValue());
        assertTrue(repository.catalog.allTasks().isEmpty());
    }

    @Test public void retainedDiscardConfirmationCannotConfirmTheCurrentDeletePrompt() {
        TaskId id = tasks.catalog.definitions.create(TaskDefinition.basic("Behalten", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        worker.runAll();
        java.util.function.Consumer<TaskEditorAction> input = editorCallback();
        input.accept(TaskEditorAction.title("Geänderter Entwurf"));
        input.accept(TaskEditorAction.requestClose());
        assertEquals(EditorUiState.Prompt.DISCARD, editorValue().feedback.prompt);
        TaskEditorAction retainedDiscard = TaskEditorAction.confirmPrompt(editorValue().feedback.prompt);

        input.accept(TaskEditorAction.cancelPrompt());
        input.accept(TaskEditorAction.requestDelete());
        EditorUiState deletingPrompt = editorValue();
        assertEquals(EditorUiState.Prompt.DELETE, deletingPrompt.feedback.prompt);
        input.accept(retainedDiscard);

        assertSame(deletingPrompt, editorValue());
        assertNotNull(repository.catalog.findTask(id));
        assertEquals("Behalten", repository.catalog.findTask(id).title);

        TaskEditorAction confirmDelete = TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DELETE);
        input.accept(confirmDelete);
        assertTrue(editorValue().saving);
        int pendingDelete = worker.pendingCount();
        assertTrue(pendingDelete > 0);
        input.accept(confirmDelete);
        assertEquals(pendingDelete, worker.pendingCount());
        worker.runAll();

        assertNull(repository.catalog.findTask(id));
        assertFalse(editorValue().open);
        assertNull(editorViewModel.state().getValue().firstRequest());
    }

    @Test public void stepCallbacksKeepTheirStableTargetAfterReorderAndIgnoreRemovedSteps() {
        TaskId taskId = tasks.catalog.definitions.create(TaskDefinition.basic("Reihenfolge", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "B", "C")));
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(taskId.value));
        String a = editorValue().draft.steps.get(0).id;
        String b = editorValue().draft.steps.get(1).id;
        String c = editorValue().draft.steps.get(2).id;
        java.util.function.Consumer<TaskEditorAction> input = editorCallback();
        TaskEditorAction renameB = TaskEditorAction.changeStep(b, EditorStepChange.title("B geändert"));
        TaskEditorAction noteB = TaskEditorAction.changeStep(b, EditorStepChange.note("Nur B"));

        input.accept(TaskEditorAction.moveStep(b, a, false));
        input.accept(renameB);
        input.accept(noteB);
        assertEquals(List.of(b, a, c), editorValue().draft.steps.stream().map(step -> step.id).toList());
        assertEquals("B geändert", editorValue().draft.steps.get(0).text);
        assertEquals("Nur B", editorValue().draft.steps.get(0).note);
        assertEquals("A", editorValue().draft.steps.get(1).text);
        input.accept(TaskEditorAction.removeStep(b));
        EditorUiState withoutB = editorValue();
        input.accept(renameB);
        input.accept(TaskEditorAction.removeStep(b));
        input.accept(TaskEditorAction.moveStep(c, b, true));
        assertSame(withoutB, editorValue());
        input.accept(TaskEditorAction.save());

        assertEquals(List.of(a, c), repository.stepTemplates.templates(taskId).stream().map(step -> step.id).toList());
        assertEquals(List.of("A", "C"), repository.stepTemplates.templates(taskId).stream().map(step -> step.text).toList());
    }

    @Test public void conflictChoicesFromOneRenderedCallbackAccumulateBeforeSave() {
        TaskId id = tasks.catalog.definitions.create(TaskDefinition.basic("Original", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        EditorUiState base = editorValue();
        editorInput(TaskEditorAction.title("Mein Titel"));
        editorInput(TaskEditorAction.note("Meine Notiz"));
        EditorUiState stored = TaskEditorStateReducer.updateTitle(base, "Vorhandener Titel");
        stored = TaskEditorStateReducer.updateNote(stored, "Vorhandene Notiz");
        tasks.catalog.definitions.update(id, stored.definition());
        editorInput(TaskEditorAction.save());
        assertEquals(Set.of(Field.TITLE, Field.NOTE), editorValue().conflict.fields);
        java.util.function.Consumer<TaskEditorAction> input = editorCallback();

        input.accept(TaskEditorAction.chooseConflict(Field.TITLE, false));
        input.accept(TaskEditorAction.save());
        assertTrue(editorValue().open);
        assertEquals("Vorhandene Notiz", repository.catalog.findTask(id).note);
        input.accept(TaskEditorAction.chooseConflict(Field.NOTE, true));
        assertTrue(editorValue().conflict.complete());
        assertEquals(Boolean.FALSE, editorValue().conflict.choices.get(Field.TITLE));
        assertEquals(Boolean.TRUE, editorValue().conflict.choices.get(Field.NOTE));
        input.accept(TaskEditorAction.save());

        assertFalse(editorValue().open);
        assertEquals("Vorhandener Titel", repository.catalog.findTask(id).title);
        assertEquals("Meine Notiz", repository.catalog.findTask(id).note);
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

        editorViewModel.dispatch(TaskEditorAction.openNew());
        editorInput(TaskEditorAction.save());

        assertFalse(editorValue().feedback.issues.isEmpty());
        assertFalse(editorValue().saving);
    }

    @Test public void newTaskEditorOpensWithoutLoadingTheFlowCapacityCatalog() {
        repository.putCapacityResource(new de.thonktank.autosecretary.domain.model.CapacityResource(
                "shared-rack", "Wäscheständer", 2));
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);

        editorViewModel.dispatch(TaskEditorAction.openNew());

        assertTrue(editorValue().open);
        assertFalse(editorValue().loading);
        assertFalse(editorValue().dirty);
        assertEquals(0, worker.pendingCount());
        assertEquals("Wäscheständer", repository.findCapacityResource("shared-rack").name);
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
        editorInput(TaskEditorAction.requestClose());
        worker.runAll();

        assertFalse(editorValue().open);
    }

    @Test public void savingDeletedTaskKeepsDraftAndExplainsTheMissingTask() {
        var definition = TaskDefinition.basic("Alt", TaskSlot.MORNING, Recurrence.ONCE, 1, 0,
                Collections.emptyList());
        TaskId id = tasks.catalog.definitions.create(definition);
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        editorInput(TaskEditorAction.title("Neuer Titel"));
        repository.catalog.deleteTask(id);
        editorInput(TaskEditorAction.save());
        assertTrue(editorValue().open);
        assertFalse(editorValue().saving);
        assertEquals("Neuer Titel", editorValue().draft.title);
        assertTrue(editorValue().feedback.storageError.contains("existiert nicht mehr"));
        assertTrue(repository.catalog.allTasks().isEmpty());
    }

    @Test public void completedSaveCannotCloseANewerEditorGeneration() {
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), worker);
        createEditorDraft("Gespeichert");

        editorInput(TaskEditorAction.save());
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
        createEditorDraft("Nicht verloren");

        editorInput(TaskEditorAction.save());
        assertTrue(editorValue().saving);
        editorViewModel.onCleared();

        editorViewModel = newEditorViewModel(handle, new DirectExecutor());

        assertTrue(editorValue().open);
        assertFalse(editorValue().saving);
        assertEquals("Nicht verloren", editorValue().draft.title);
        assertFalse(editorValue().feedback.storageError.isEmpty());
        editorInput(TaskEditorAction.save());
        assertEquals(1, repository.catalog.allTasks().size());
    }

    @Test public void committedCreationRestoresWithoutDuplicatingOrResurrectingTheTask() {
        SavedStateHandle original = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(original, worker);
        createEditorDraft("Nur einmal");
        editorInput(TaskEditorAction.save());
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
        TaskId id = tasks.catalog.definitions.create(TaskDefinition.basic("Original", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        SavedStateHandle handle = new SavedStateHandle();
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        EditorUiState base = editorValue();
        editorInput(TaskEditorAction.title("Mein Titel"));
        editorInput(TaskEditorAction.note("Meine Notiz"));
        EditorUiState other = TaskEditorStateReducer.updateTitle(base, "Titel aus der Verwaltung");
        other = TaskEditorStateReducer.updateNote(other, "Vorhandene Notiz");
        other = TaskEditorStateReducer.updateDuration(other, 25);
        tasks.catalog.definitions.update(id, other.definition());
        editorInput(TaskEditorAction.save());
        assertEquals(Set.of(Field.TITLE, Field.NOTE), editorValue().conflict.fields);
        editorInput(TaskEditorAction.chooseConflict(Field.TITLE, false));
        Bundle reference = new Bundle(handle.<Bundle>get("editor"));
        assertEquals(Set.of("session_id"), reference.keySet());
        editorViewModel.onCleared();
        SavedStateHandle restored = new SavedStateHandle();
        restored.set("editor", reference);
        editorViewModel = newEditorViewModel(restored, new DirectExecutor());
        assertEquals(Boolean.FALSE, editorValue().conflict.choices.get(Field.TITLE));
        assertFalse(editorValue().conflict.complete());
        editorInput(TaskEditorAction.save());
        assertEquals("Vorhandene Notiz", repository.catalog.findTask(id).note);
        tasks.catalog.definitions.update(id, TaskEditorStateReducer.updateNote(other, "Noch neuer").definition());
        editorInput(TaskEditorAction.chooseConflict(Field.NOTE, true));
        editorInput(TaskEditorAction.save());
        assertEquals(Set.of(Field.NOTE), editorValue().conflict.fields);
        assertEquals("Noch neuer", editorValue().conflict.stored.note);
        assertEquals("Meine Notiz", editorValue().conflict.mine.note);
        editorInput(TaskEditorAction.chooseConflict(Field.NOTE, true));
        editorInput(TaskEditorAction.save());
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
        TaskId id = tasks.catalog.definitions.create(limited);
        tasks.today.materializeDue.execute();
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        assertEquals(Integer.valueOf(0), editorValue().draft.remainingCount);
        editorInput(TaskEditorAction.title("Umbenannt"));
        editorInput(TaskEditorAction.save());
        assertFalse(editorValue().open);
        Task stored = repository.catalog.findTask(id);
        assertEquals("Umbenannt", stored.title);
        assertEquals(Integer.valueOf(0), stored.calendar.remainingCount);
    }

    @Test public void committedUpdateCannotReplaceNewerEditsOrRecreateDeletedTask() {
        TaskId id = tasks.catalog.definitions.create(TaskDefinition.basic("Original", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A")));
        var originalHandle = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        editorViewModel = newEditorViewModel(originalHandle, worker);
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        worker.runAll();
        editorInput(TaskEditorAction.title("Erste Fassung"));
        addEditorStep("B");
        EditorUiState first = editorValue();
        editorInput(TaskEditorAction.save());
        Bundle beforeCommit = new Bundle(originalHandle.<Bundle>get("editor"));
        String session = beforeCommit.getString("session_id");
        worker.runAll();
        EditorUiState applied = EditorUiState.edit(tasks.catalog.loadTaskCatalog.find(id));
        assertEquals(List.of("A", "B"), applied.draft.steps.stream().map(step -> step.text).toList());
        // Retrying the identical request must keep the database-generated ID of the new B step.
        tasks.catalog.saveTaskConfiguration.updateOnce(session, id, first.baseline.definition(), first.definition());
        assertEquals(applied.baseline, EditorUiState.edit(tasks.catalog.loadTaskCatalog.find(id)).baseline);
        editorViewModel.onCleared();

        var freshHandle = new SavedStateHandle();
        editorViewModel = newEditorViewModel(freshHandle, new DirectExecutor());
        editorViewModel.dispatch(TaskEditorAction.open(id.value));
        assertFalse(session.equals(freshHandle.<Bundle>get("editor").getString("session_id")));
        editorInput(TaskEditorAction.title("Neue Fassung"));
        editorInput(TaskEditorAction.toggleTime(TimeOfDay.EVENING));
        editorInput(TaskEditorAction.toggleTime(TimeOfDay.MORNING));
        editorInput(TaskEditorAction.recurrence(Recurrence.ONCE));
        editorInput(TaskEditorAction.changeStep(editorValue().draft.steps.get(0).id, EditorStepChange.title("A!")));
        addEditorStep("C");
        editorInput(TaskEditorAction.save());
        EditorUiState newer = EditorUiState.edit(tasks.catalog.loadTaskCatalog.find(id));
        assertEquals("Neue Fassung", newer.draft.title);
        assertEquals(TaskSlot.EVENING, newer.draft.slot);
        assertEquals(List.of("A!", "B", "C"), newer.draft.steps.stream().map(step -> step.text).toList());
        assertEquals(applied.draft.steps.get(1).id, newer.draft.steps.get(1).id);
        editorViewModel.onCleared();

        for (boolean deleted : new boolean[]{false, true}) {
            if (deleted) repository.catalog.deleteTask(id);
            var handle = new SavedStateHandle();
            handle.set("editor", new Bundle(beforeCommit));
            editorViewModel = newEditorViewModel(handle, new DirectExecutor());
            assertFalse(editorValue().open);
            assertNull(editorViewModel.state().getValue().firstRequest());
            tasks.catalog.saveTaskConfiguration.updateOnce(session, id, first.baseline.definition(), first.definition());
            if (deleted) assertNull(tasks.catalog.loadTaskCatalog.find(id));
            else assertEquals(newer.baseline, EditorUiState.edit(tasks.catalog.loadTaskCatalog.find(id)).baseline);
            editorViewModel.onCleared();
            editorViewModel = null;
        }
    }

    @Test public void migratesInlineWizardWithItsOriginalCreationReceipt() {
        var handle = new SavedStateHandle();
        EditorUiState draft = TaskEditorTestFixtures.withLabels(EditorUiState.create(), "Altdaten  ", TaskSlot.MIDDAY,
                Recurrence.DAILY, 2, 0, List.of("Eins", "Zwei")).withPage(EditorUiState.Page.STEPS, true);
        Bundle old = draft.toBundle();
        old.putString("creation_request", "legacy-request");
        handle.set("editor", old);
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());

        assertEquals(draft.draft.title, editorValue().draft.title);
        assertEquals(draft.navigation.page, editorValue().navigation.page);
        Bundle reference = handle.get("editor");
        assertEquals(Set.of("session_id", "creation_request"), reference.keySet());
        assertEquals("legacy-request", reference.getString("creation_request"));
        editorViewModel.onCleared();
        java.io.File file = new java.io.File(sessionDirectory(), reference.getString("session_id"));
        assertTrue(file.isFile());
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        assertTrue(editorValue().dirty);
        editorInput(TaskEditorAction.save());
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
        editorViewModel = new TaskEditorViewModel(tasks.catalog, tasks.currentDay(() -> { }), clock, logger,
                new AndroidUiTextProvider(context), new SavedStateHandle(), new DirectExecutor(), root);
        createEditorDraft("Speicherfehler");
        addEditorStep("Schritt");

        editorInput(TaskEditorAction.save());
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertEquals("Speicherfehler", editorValue().draft.title);
        assertFalse(editorValue().feedback.storageError.isEmpty());
        assertTrue(root.delete());
        editorInput(TaskEditorAction.save());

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
        handle.remove("editor_request_sequence");
        editorViewModel = newEditorViewModel(handle, new DirectExecutor());
        assertEquals(pending.id, editorViewModel.state().getValue().firstRequest().id);

        assertEquals(pending.id, "task-editor:" + handle.get("editor_request_sequence"));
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
        tasks.catalog.definitions.create(definition);
        refreshDatabase();
        viewModel.dispatch(new TodayAction.SelectTask(value().today().openTasks.get(0).row.actionTarget.item));
        String stepId = value().today().focus.steps.get(0).id;

        viewModel.dispatch(new TodayAction.AdjustRepetition(stepId, 1));
        viewModel.dispatch(new TodayAction.AdjustRepetition(stepId, 1));

        assertEquals(14, value().repetitionInput.value);
        assertTrue(repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions()
                .isEmpty());

        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));

        assertNull(value().repetitionInput.stepId);
        assertEquals(Collections.singletonList(14),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
    }

    @Test public void todayCommandsDeduplicateByKindAndTargetUntilTheWorkerFinishes() {
        TaskId task = tasks.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "B", "C")));
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(new SavedStateHandle(), worker);
        worker.runAll();
        String occurrence = repository.today.openOccurrence(task).id;
        var steps = repository.steps.occurrenceSteps(occurrence);
        String first = steps.get(0).id;
        String second = steps.get(1).id;
        UiCommand toggleFirst = new UiCommand(UiCommand.Kind.TOGGLE_STEP, first);
        UiCommand advanceFirst = new UiCommand(UiCommand.Kind.ADVANCE_TODAY_STEP, first);
        UiCommand toggleSecond = new UiCommand(UiCommand.Kind.TOGGLE_STEP, second);

        viewModel.dispatch(new TodayAction.ToggleStep(first));
        int pending = worker.pendingCount();
        assertEquals(1, pending);
        viewModel.dispatch(new TodayAction.ToggleStep(first));
        assertEquals(pending, worker.pendingCount());
        viewModel.dispatch(new TodayAction.AdvanceStep(first));
        viewModel.dispatch(new TodayAction.ToggleStep(second));

        assertEquals(Set.of(toggleFirst, advanceFirst, toggleSecond), value().runningActions);
        assertEquals(3, worker.pendingCount());
        assertFalse(repository.steps.findOccurrenceStep(first).done);
        assertTrue(value().rewards.pending.isEmpty());

        worker.runNext();
        assertEquals(Set.of(advanceFirst, toggleSecond), value().runningActions);
        assertTrue(repository.steps.findOccurrenceStep(first).done);
        assertEquals(new RewardAnchorKey(RewardAnchorKey.Kind.STEP, first),
                value().rewards.first().source);

        worker.runAll();
        assertTrue(value().runningActions.isEmpty());
        assertFalse(value().loading);
        assertTrue(value().requests.isEmpty());
        assertTrue(repository.steps.findOccurrenceStep(first).done);
        assertTrue(repository.steps.findOccurrenceStep(second).done);
        assertFalse(repository.steps.findOccurrenceStep(steps.get(2).id).done);
        assertEquals(2, value().rewards.pending.size());
        assertEquals(new RewardAnchorKey(RewardAnchorKey.Kind.STEP, second),
                value().rewards.pending.get(1).source);
        assertEquals(2, repository.rewards.rewardBookings(occurrence).size());
    }

    @Test public void todayCommandFailuresRetainTheirFeedbackPolicyAndAllowRetry() {
        TaskId task = tasks.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "B", "C")));
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());
        String occurrence = repository.today.openOccurrence(task).id;
        var steps = repository.steps.occurrenceSteps(occurrence);
        String first = steps.get(0).id;
        String second = steps.get(1).id;
        String generic = context.getString(R.string.error_change_save);

        viewModel.dispatch(new TodayAction.RemoveTodayStep("missing-step"));
        acknowledgeTodayCommandError(context.getString(R.string.error_step_remove));

        nextRewardFailure = new IllegalArgumentException("Invalid reward input");
        viewModel.dispatch(new TodayAction.ToggleStep(first));
        assertNull(nextRewardFailure);
        acknowledgeTodayCommandError("Invalid reward input");

        nextRewardFailure = new IllegalArgumentException(" ");
        viewModel.dispatch(new TodayAction.ToggleStep(first));
        assertNull(nextRewardFailure);
        acknowledgeTodayCommandError(generic);

        nextRewardFailure = new IllegalStateException("Internal reward failure");
        viewModel.dispatch(new TodayAction.ToggleStep(first));
        assertNull(nextRewardFailure);
        acknowledgeTodayCommandError(generic);

        nextRewardFailure = new IllegalArgumentException("Advance must not expose this detail");
        viewModel.dispatch(new TodayAction.AdvanceStep(second));
        assertNull(nextRewardFailure);
        acknowledgeTodayCommandError(generic);

        assertFalse(repository.steps.findOccurrenceStep(first).done);
        assertFalse(repository.steps.findOccurrenceStep(second).done);
        assertTrue(repository.rewards.rewardBookings(occurrence).isEmpty());

        viewModel.dispatch(new TodayAction.ToggleStep(first));
        viewModel.dispatch(new TodayAction.AdvanceStep(second));

        assertTrue(repository.steps.findOccurrenceStep(first).done);
        assertTrue(repository.steps.findOccurrenceStep(second).done);
        assertTrue(value().runningActions.isEmpty());
        assertTrue(value().requests.isEmpty());
        assertEquals(2, value().rewards.pending.size());
        assertEquals(2, repository.rewards.rewardBookings(occurrence).size());
        assertEquals(new RewardAnchorKey(RewardAnchorKey.Kind.STEP, second),
                value().rewards.pending.get(1).source);
    }

    private void acknowledgeTodayCommandError(String message) {
        assertTrue(value().runningActions.isEmpty());
        assertFalse(value().loading);
        assertTrue(value().rewards.pending.isEmpty());
        assertEquals(1, value().requests.size());
        TodayRequest error = value().firstRequest();
        assertEquals(TodayRequest.Kind.ERROR, error.kind);
        assertEquals(message, error.message);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest(error.id));
        assertTrue(value().requests.isEmpty());
    }

    @Test public void todayOnlyRewritesPendingWorkWhenTheQueueChanges() {
        SavedStateHandle handle = new SavedStateHandle();
        viewModel = newViewModel(handle, new DirectExecutor());
        var menu = new TodayAction.OpenTaskMenu(TaskActionTarget.of("task",
                TodayItemTarget.occurrence("occ"), "Titel", TaskSlot.MORNING, false, false));
        viewModel.dispatch(menu);
        var original = value().requests;
        Bundle saved = handle.get("today_requests");
        assertNotNull(saved);

        viewModel.dispatch(menu);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest("obsolete"));
        preferences.setFocusStepLimit(FocusStepLimit.THREE);
        assertEquals(FocusStepLimit.THREE, value().focusStepLimit);
        assertSame(original, value().requests);
        assertSame(saved, handle.get("today_requests"));

        viewModel.dispatch(new TodayAction.RequestClose("second", "Andere Aufgabe"));
        viewModel.dispatch(new TodayAction.RequestDeleteTask(original.get(0).id));
        assertEquals(TodayRequest.Kind.TASK_MENU, original.get(0).kind);
        assertEquals(1, original.size());
        var confirmation = value().firstRequest();
        assertEquals(TodayRequest.Kind.CONFIRM_DELETE, confirmation.kind);
        viewModel.onCleared();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals(confirmation.id, value().firstRequest().id);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest(confirmation.id));
        assertEquals("second", value().firstRequest().taskId);
    }

    @Test public void todayMenuRequestRestoresAndTransitionsAtomically() {
        SavedStateHandle handle = new SavedStateHandle();
        viewModel = newViewModel(handle, new DirectExecutor());
        TaskActionTarget target = TaskActionTarget.of("menu-task",
                TodayItemTarget.occurrence("menu-occurrence"),
                "Menüaufgabe", TaskSlot.MIDDAY, false, false);

        viewModel.dispatch(new TodayAction.OpenTaskMenu(target));
        viewModel.dispatch(new TodayAction.OpenTaskMenu(target));

        assertEquals(1, value().requests.size());
        TodayRequest menu = value().firstRequest();
        assertNotNull(menu);
        assertEquals(TodayRequest.Kind.TASK_MENU, menu.kind);
        viewModel.onCleared();
        handle.set("today_request_sequence", 0L);
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals(menu.id, value().firstRequest().id);

        assertEquals(menu.id, "today-request-" + handle.get("today_request_sequence"));
        viewModel.dispatch(new TodayAction.RequestDeleteTask(menu.id));

        assertEquals(1, value().requests.size());
        TodayRequest confirmation = value().firstRequest();
        assertEquals(TodayRequest.Kind.CONFIRM_DELETE, confirmation.kind);
        assertFalse(menu.id.equals(confirmation.id));
        assertNull(value().request(menu.id));
        viewModel.dispatch(new TodayAction.AcknowledgeRequest(menu.id));
        assertEquals(confirmation.id, value().firstRequest().id);
        viewModel.onCleared();
        viewModel = newViewModel(handle, new DirectExecutor());
        assertEquals(confirmation.id, value().firstRequest().id);

        viewModel.dispatch(new TodayAction.AcknowledgeRequest(confirmation.id));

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

    @Test public void minuteTickRecoversCalendarWithoutReadingOrPreparingTasks() {
        RecordingCalendarProvider provider = RecordingCalendarProvider.install(context);
        provider.returnNull = true;
        CalendarRepository calendar = new CalendarRepository(context, clock, new SystemZoneIdProvider(),
                preferences::calendarPolicy, logger, new AndroidUiTextProvider(context));
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor(), calendar);
        assertEquals(context.getString(R.string.calendar_provider_unavailable),
                value().today().calendar.get(0).title);
        assertEquals(1, provider.queries);
        trace.clear();
        provider.returnNull = false;
        provider.add("Zurück", 0L, true);
        clock.setTime(LocalTime.of(10, 16));
        clockTick.run();

        assertEquals("Zurück", value().today().calendar.get(0).title);
        assertEquals(2, provider.queries);
        assertTrue(trace.snapshot().toString(), trace.snapshot().isEmpty());
    }

    @Test public void todayRefreshDoesNotExecuteTheManagementCatalogQuery() {
        viewModel = newViewModel(new SavedStateHandle());
        trace.clear();

        calendarInvalidations.materializeExternalChange();

        long inventoryReads = trace.readSql().stream()
                .filter(sql -> sql.equalsIgnoreCase("SELECT * FROM tasks") || RoomTrace.isDashboardCatalog(sql))
                .count();
        assertEquals("Calendar changes reuse the existing task dashboard",
                0L, inventoryReads);
    }

    @Test public void managementCatalogSkipsAnUnrelatedRoomWriteAndReloadsChangedTasks() {
        TaskManagementViewModel management = newTaskManagementViewModel(new SavedStateHandle());
        try {
            trace.clear();
            database.rewards().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(20));
            refreshDatabase();
            assertFalse(trace.readSql().stream().anyMatch(sql -> sql.trim().equalsIgnoreCase("select * from tasks")));

            tasks.catalog.definitions.create(TaskDefinition.basic("Neue Aufgabe", TaskSlot.MORNING,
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
        tasks.catalog.definitions.create(new TaskDefinition("Reihenfolge", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", java.util.Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "A", 0, StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 1, "B", 0, StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 2, "C", 0, StepAmount.none(), ""))));
        refreshDatabase();
        viewModel.dispatch(new TodayAction.SelectTask(value().today().openTasks.get(0).row.actionTarget.item));
        List<de.thonktank.autosecretary.presentation.today.FocusStepUiModel> steps =
                value().today().focus.steps;
        String first = steps.get(0).id;
        List<String> canonical = steps.stream().map(step -> step.id)
                .collect(java.util.stream.Collectors.toList());
        List<String> preview = new ArrayList<>(canonical);
        preview.remove(first);
        preview.add(first);
        trace.clear();
        calendarLoads.set(0);

        viewModel.dispatch(new TodayAction.BeginReorder(first, canonical));
        viewModel.dispatch(new TodayAction.PreviewReorder(first, preview));
        viewModel.dispatch(new TodayAction.DropReorder(first, null));

        assertEquals(0, calendarLoads.get());
        assertEquals(first, value().today().focus.steps.get(2).id);
        long dashboardReads = trace.readSql().stream()
                .filter(RoomTrace::isDashboardCatalog)
                .count();
        assertEquals(1L, dashboardReads);
    }

    @Test public void completionReloadsOnlyTodayAndPreservesSiblingPresentationState() {
        AtomicInteger calendarLoads = new AtomicInteger();
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor(), calendarLoads);
        editorViewModel = newEditorViewModel(new SavedStateHandle(), new DirectExecutor());
        tasks.catalog.definitions.create(TaskDefinition.basic("Abschließen", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        refreshDatabase();
        editorViewModel.dispatch(TaskEditorAction.openNew());
        preferences.setFocusStepLimit(FocusStepLimit.THREE);
        EditorUiState editorBefore = editorValue();
        viewModel.dispatch(new TodayAction.SelectTask(value().today().openTasks.get(0).row.actionTarget.item));
        String occurrenceId = value().today().focus.itemId();
        calendarLoads.set(0);

        viewModel.dispatch(new TodayAction.CompleteOccurrence(occurrenceId));

        assertEquals(0, calendarLoads.get());
        assertSame(editorBefore, editorValue());
        assertEquals(FocusStepLimit.THREE, value().focusStepLimit);
        assertTrue(value().today().completedToday.stream()
                .anyMatch(done -> done.occurrenceId.equals(occurrenceId)));
        RewardEffect reward = value().rewards.first();
        assertNotNull(reward);
        viewModel.dispatch(new TodayAction.OpenTaskMenu(TaskActionTarget.of(
                "parallel-task", TodayItemTarget.occurrence("parallel-occurrence"), "Parallel",
                TaskSlot.MIDDAY, false, false)));
        TodayUiModel afterCompletion = value().today();
        String requestId = value().firstRequest().id;

        viewModel.dispatch(new TodayAction.AcknowledgeReward(reward.id));

        assertNull(value().rewards.first());
        assertSame(afterCompletion, value().today());
        assertEquals(requestId, value().firstRequest().id);
    }

    @Test public void rewardPublicationCannotExposeAQueueSnapshotCreatedBeforeStateLock() throws Exception {
        viewModel = newViewModel(new SavedStateHandle(), new DirectExecutor());

        Method enqueueReward = TodayViewModel.class.getDeclaredMethod(
                "enqueueReward", RewardReceipt.class, UiCommand.class);
        enqueueReward.setAccessible(true);
        enqueueReward.invoke(viewModel, rewardReceipt("reward-a"),
                new UiCommand(UiCommand.Kind.COMPLETE, "occurrence-a"));
        assertEquals("reward-a", value().rewards.first().id);

        java.lang.reflect.Field stateLockField = TodayViewModel.class.getDeclaredField("stateLock");
        stateLockField.setAccessible(true);
        Object stateLock = stateLockField.get(viewModel);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch allowInvocation = new CountDownLatch(1);
        CountDownLatch invocationStarted = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread second = new Thread(() -> {
            started.countDown();
            try {
                allowInvocation.await();
                invocationStarted.countDown();
                enqueueReward.invoke(viewModel, rewardReceipt("reward-b"),
                        new UiCommand(UiCommand.Kind.COMPLETE, "occurrence-b"));
            } catch (Throwable error) {
                failure.set(error);
            }
        }, "reward-publication-race");

        try {
            synchronized (stateLock) {
                second.start();
                assertTrue(started.await(1, TimeUnit.SECONDS));
                allowInvocation.countDown();
                assertTrue(invocationStarted.await(1, TimeUnit.SECONDS));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
                while (second.getState() != Thread.State.BLOCKED
                        && System.nanoTime() < deadline) Thread.yield();
                assertEquals(Thread.State.BLOCKED, second.getState());
                assertEquals(1, value().rewards.pending.size());

                viewModel.dispatch(new TodayAction.AcknowledgeReward("reward-a"));
                assertNull(value().rewards.first());
            }
        } finally {
            second.join(TimeUnit.SECONDS.toMillis(1));
        }

        assertFalse(second.isAlive());
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertEquals(1, value().rewards.pending.size());
        assertEquals("reward-b", value().rewards.first().id);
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
        management.dispatch(TaskManagementAction.modeChanged(TaskManagementUiState.Mode.SORT));
        management.dispatch(TaskManagementAction.weekdayChanged(4));
        String cardKey = TaskListCatalog.cardKey("rotation-task", TaskSlot.MORNING);
        management.dispatch(TaskManagementAction.cardToggled(cardKey));

        android.os.Bundle stored = handle.get("all_tasks_filter");
        TaskManagementPresentationState restored = new TaskManagementSavedStateAdapter().decode(stored);
        var filters = TaskListSavedControls.filter(handle.get("task_list_controls"));
        assertEquals("Gym", filters.query);
        assertEquals(TaskListFilter.Status.ACTIVE, filters.status);
        assertEquals(java.util.EnumSet.of(TaskSlot.EVENING), filters.slots);
        assertEquals(java.util.EnumSet.of(Recurrence.WEEKDAYS), filters.recurrences);
        assertEquals(4, restored.sortWeekday);
        assertFalse(((Bundle) handle.get("task_list_controls")).containsKey("weekday"));
        assertEquals(TaskManagementUiState.Mode.SORT, restored.mode);
        assertTrue(restored.expandedCardKeys.contains(cardKey));
        assertNotNull(management.state().getValue());
        management.onCleared();

        TaskManagementViewModel afterRotation = newTaskManagementViewModel(handle);
        assertEquals("Gym", afterRotation.state().getValue().content.query);
        assertEquals(TaskManagementUiState.Mode.SORT, afterRotation.state().getValue().content.mode);
        assertEquals(4, afterRotation.state().getValue().content.weekday);
        assertTrue(afterRotation.state().getValue().content.expandedCardKeys.contains(cardKey));
        afterRotation.onCleared();
    }

    @Test public void legacySharedWeekdayMigratesLocallyBeforeControlsAreRewritten() {
        for (TaskManagementUiState.Mode mode : TaskManagementUiState.Mode.values()) {
            for (Integer local : java.util.Arrays.asList(null, 0, 6)) {
                SavedStateHandle handle = new SavedStateHandle();
                Bundle presentation = new Bundle();
                presentation.putString("mode", mode.name());
                presentation.putInt("weekday", 3);
                if (local != null) presentation.putInt("sort_weekday", local);
                handle.set("all_tasks_filter", presentation);
                Bundle shared = new Bundle();
                shared.putInt("weekday", 4);
                shared.putString("query", "Gym");
                shared.putBoolean("priorityOrder", false);
                handle.set("task_list_controls", shared);
                TaskManagementViewModel management = newTaskManagementViewModel(handle);
                int expected = local == null ? 4 : local;
                var content = management.state().getValue().content;
                assertEquals(expected, content.presentation.sortWeekday);
                assertEquals(mode == TaskManagementUiState.Mode.SORT ? expected : 0, content.weekday);
                assertEquals("Gym", content.query);
                assertEquals(Boolean.FALSE, content.presentation.priorityOrder);
                assertFalse(((Bundle) handle.get("task_list_controls")).containsKey("weekday"));
                management.dispatch(TaskManagementAction.modeChanged(TaskManagementUiState.Mode.LIST));
                management.dispatch(TaskManagementAction.resetFilters());
                management.dispatch(TaskManagementAction.modeChanged(TaskManagementUiState.Mode.SORT));
                assertEquals(expected, management.state().getValue().content.weekday);
                management.dispatch(TaskManagementAction.resetFilters());
                assertEquals(0, management.state().getValue().content.weekday);
                management.onCleared();
            }
        }
        SavedStateHandle oldest = new SavedStateHandle();
        Bundle presentation = new Bundle();
        presentation.putInt("weekday", 3);
        oldest.set("all_tasks_filter", presentation);
        TaskManagementViewModel management = newTaskManagementViewModel(oldest);
        assertEquals(0, management.state().getValue().content.weekday);
        management.dispatch(TaskManagementAction.modeChanged(TaskManagementUiState.Mode.SORT));
        assertEquals(3, management.state().getValue().content.weekday);
        management.onCleared();
    }

    @Test public void managementCommandIsReprojectedThroughRoomWithoutABrokerSignal() {
        tasks.catalog.definitions.create(TaskDefinition.basic("Sortieren", TaskSlot.MORNING,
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

    @Test public void choosingScopeWhileLoadingPreservesPendingSelectionAndIgnoresOldNavigation() {
        var task = tasks.catalog.definitions.create(TaskDefinition.basic("Später", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String id = repository.today.openOccurrence(task).id;
        repository.placements.setTodayHidden(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.OCCURRENCE,
                id, TODAY, true);
        String key = "OCCURRENCE:" + id;
        var handle = new SavedStateHandle();
        handle.set("today_selected_item", key);
        handle.set("task_list_scope_all", false);
        TaskListStateOwner.restoreLegacyScope(handle, true);
        ManualExecutor worker = new ManualExecutor();
        viewModel = newViewModel(handle, worker);
        assertEquals(TaskListScope.TODAY, value().today().scope);
        viewModel.dispatch(new TodayAction.ChooseScope(TaskListScope.ALL));
        assertTrue(value().loading);
        assertEquals(TaskListScope.ALL, value().today().scope);
        assertEquals(key, handle.get("today_selected_item"));
        worker.runAll();
        assertFalse(value().loading);
        assertEquals(key, value().today().focus.actionTarget.item.key());
        viewModel.dispatch(new TodayAction.ChooseScope(TaskListScope.TODAY));
        assertNull(value().today().focus);
        assertNull(handle.get("today_selected_item"));
        assertEquals(Boolean.FALSE, handle.get("task_list_scope_all"));
    }

    @Test public void restoredAllSelectionSurvivesImmediateAndDelayedReads() {
        var task = tasks.catalog.definitions.create(TaskDefinition.basic("Später", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String id = repository.today.openOccurrence(task).id;
        repository.placements.setTodayHidden(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.OCCURRENCE,
                id, TODAY, true);
        String key = "OCCURRENCE:" + id;
        for (boolean legacy : List.of(true, false)) {
            SavedStateHandle handle = new SavedStateHandle();
            handle.set("today_selected_item", key);
            if (!legacy) handle.set("task_list_scope_all", true);
            TaskListStateOwner.restoreLegacyScope(handle, legacy);
            if (legacy) {
                ManualExecutor worker = new ManualExecutor();
                viewModel = newViewModel(handle, worker);
                assertEquals(TaskListScope.ALL, value().today().scope);
                assertTrue(value().loading);
                worker.runAll();
            } else viewModel = newViewModel(handle);
            assertEquals(TaskListScope.ALL, value().today().scope);
            assertEquals(key, handle.get("today_selected_item"));
            assertTrue(value().today().openTasks.isEmpty());
            assertEquals(key, value().today().focus.actionTarget.item.key());
            viewModel.onCleared();
            viewModel = null;
        }
        SavedStateHandle missing = new SavedStateHandle();
        missing.set("today_selected_item", "OCCURRENCE:removed");
        TaskListStateOwner.restoreLegacyScope(missing, true);
        viewModel = newViewModel(missing);
        assertNull(missing.get("today_selected_item"));
    }

    @Test public void dayOrderAcceptsOnlyTodayExecutionsEvenWhenAllShowsTheFullDetail() {
        var visible = FocusTaskFixtures.task("task", "Routine").occurrence("first").build();
        var full = FocusTaskFixtures.task("task", "Routine").occurrence("first")
                .steps(List.of(FocusTaskFixtures.simpleStep("held", "Morgen", false))).build();
        var later = FocusTaskFixtures.task("task", "Routine").occurrence("second").slot(TaskSlot.EVENING).build();
        var open = new TodayUiModel.OpenTask(visible);
        var replacement = new TodayUiModel.OpenTask(full, full.actionTarget.slot, "", TODAY, false, true);
        var extra = new TodayUiModel.OpenTask(later, later.actionTarget.slot, "", TODAY, true, false);
        var overview = TodayUiModel.overview(new XpProgress(0),
                List.of(), List.of(), List.of(open), List.of(), List.of(extra, replacement))
                .withCalendar(DashboardFixtures.calendarEvents());
        var catalog = TaskListCatalog.empty();
        var today = new TaskListProjection(overview, catalog, false);
        var all = new TaskListProjection(overview.select(null, TaskListScope.ALL), catalog, false);
        var selected = overview.select(open.key());
        assertSame(overview.openTasks, selected.openTasks);
        assertSame(visible, selected.focus);
        assertTrue(today.matches(selected, catalog, false));
        assertFalse(today.matches(selected.select(null, TaskListScope.ALL), catalog, false));
        assertFalse(today.matches(selected, catalog, true));
        assertFalse(today.matches(selected.withCalendar(List.of()), catalog, false));
        assertEquals(1, today.taskCount);
        var row = today.rows.stream().filter(TaskListProjection.Execution.class::isInstance)
                .map(TaskListProjection.Execution.class::cast).findFirst().orElseThrow();
        assertSame(open, row.task);
        assertFalse(row.multiple);
        assertNull(overview.select(extra.key()).focus);
        assertEquals(2, all.rows.size());
        assertSame(replacement, ((TaskListProjection.Execution) all.rows.get(0)).task);
        assertSame(full, overview.select(open.key(), TaskListScope.ALL).focus);
        assertTrue(TaskListDrop.movable(all.rows.get(0), false));
        assertSame(extra, ((TaskListProjection.Execution) all.rows.get(1)).task);
        assertSame(later, overview.select(extra.key(), TaskListScope.ALL).focus);
        assertFalse(TaskListDrop.movable(all.rows.get(1), false));
        assertFalse(TaskListDrop.compatible(all.rows.get(0), all.rows.get(1), false));
        TaskListDrop.commit(all.rows.get(0), all.rows.get(1), false, false,
                action -> fail("Only Today executions can anchor a day move"),
                action -> fail("Day moves cannot change priority"));
        assertTrue(all.rows.stream().allMatch(r -> r instanceof TaskListProjection.Execution e && e.multiple));
    }

    @Test public void taskRowDropUsesExecutionKeysForDayOrderAndDefinitionIdsForPriority() {
        var first = tasks.catalog.definitions.create(TaskDefinition.basic("Erste", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        var second = tasks.catalog.definitions.create(TaskDefinition.basic("Zweite", TaskSlot.EVENING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        tasks.today.materializeDue.execute();
        String firstKey = "OCCURRENCE:" + repository.today.openOccurrence(first).id;
        String secondKey = "OCCURRENCE:" + repository.today.openOccurrence(second).id;
        viewModel = newViewModel(new SavedStateHandle());
        var catalog = TaskManagementUiState.from(tasks.catalog.loadTaskCatalog.execute(),
                TaskManagementPresentationState.defaults());
        var rows = TaskListProjection.rows(value().today(), catalog.listCatalog, false);
        var source = rows.stream().filter(r -> firstKey.equals(r.key)).findFirst().orElseThrow();
        var target = rows.stream().filter(r -> secondKey.equals(r.key)).findFirst().orElseThrow();
        var day = new java.util.ArrayList<TodayAction>();
        var priority = new java.util.ArrayList<TaskManagementAction>();
        assertTrue(TaskListDrop.movable(source, false));
        assertTrue(TaskListDrop.movable(target, false));
        assertTrue(TaskListDrop.compatible(source, target, true));
        assertEquals(firstKey, TaskListDrop.group(source, false));
        assertEquals(first.value, TaskListDrop.group(source, true));
        TaskListDrop.commit(source, target, true, false, day::add, priority::add);
        TaskListDrop.commit(source, target, false, true, day::add, priority::add);
        assertEquals(1, day.size());
        var drop = (TodayAction.ReorderTask) day.get(0);
        assertEquals(firstKey, drop.source.key());
        assertEquals(secondKey, drop.anchor.key());
        assertTrue(drop.after);
        assertEquals(1, priority.size());
        var move = (TaskManagementAction.ReorderPriority) priority.get(0);
        assertEquals(first, move.source);
        assertEquals(second, move.target);
        assertFalse(move.after);
    }

    @Test public void chatRevealsTheExactHiddenExecutionAndPreservesVisibleFilters() {
        var task = tasks.catalog.definitions.create(TaskDefinition.basic("Später", TaskSlot.MORNING,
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
            list.setControls(TaskListFilter.defaults().withQuery("verborgen"), false);
            var catalog = management.state().getValue().content.listCatalog;
            assertFalse(list.openExecution("FLOW_TASK_SHEET:" + id, catalog));
            assertEquals("verborgen", management.state().getValue().content.query);

            String key = "OCCURRENCE:" + id;
            assertTrue(list.openExecution(key, catalog));
            assertEquals(TaskListScope.ALL, value().today().scope);
            assertEquals(key, value().today().focus.actionTarget.item.key());
            assertEquals("", management.state().getValue().content.query);
            assertEquals(Boolean.FALSE, management.state().getValue().content.presentation.priorityOrder);

            list.setControls(TaskListFilter.defaults().withQuery("Später"), false);
            assertTrue(list.openExecution(key, management.state().getValue().content.listCatalog));
            assertEquals("Später", management.state().getValue().content.query);
            assertEquals(key, value().today().focus.actionTarget.item.key());
            assertEquals(Boolean.TRUE, handle.get("task_list_scope_all"));
        } finally {
            management.onCleared();
        }
    }

    @Test public void acknowledgedRestoredRequestCannotConfirmAnotherDeletionAfterSecondRestore() {
        TaskId next = tasks.catalog.definitions.create(TaskDefinition.basic("Nächste", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        SavedStateHandle handle = new SavedStateHandle();
        var original = newTaskManagementViewModel(handle);
        original.dispatch(TaskManagementAction.deleteRequested(TaskId.of("first"), "Erste"));
        String oldId = original.state().getValue().firstRequest().id;
        original.onCleared();

        // A legacy checkpoint has the pending request but a stale sequence.
        handle.set("all_tasks_request_sequence", 0L);
        var restored = newTaskManagementViewModel(handle);
        restored.dispatch(TaskManagementAction.acknowledgeRequest(oldId));
        assertNull(restored.state().getValue().firstRequest());
        restored.onCleared();

        var reopened = newTaskManagementViewModel(handle);
        try {
            reopened.dispatch(TaskManagementAction.deleteRequested(next, "Nächste"));
            var pending = reopened.state().getValue().firstRequest();
            reopened.dispatch(TaskManagementAction.confirmDelete(oldId));
            assertNotNull(repository.catalog.findTask(next));
            assertSame(pending, reopened.state().getValue().firstRequest());
            assertEquals("all-tasks:2", pending.id);
        } finally {
            reopened.onCleared();
        }
    }

    @Test public void managementRequestSurvivesRecreationUntilExplicitConfirmation() {
        tasks.catalog.definitions.create(TaskDefinition.basic("Löschen", TaskSlot.MORNING,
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

        tasks.catalog.definitions.create(TaskDefinition.basic("Gemeinsame Wahrheit", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        refreshDatabase();

        assertTrue((value().today().focus != null
                        && "Gemeinsame Wahrheit".equals(value().today().focus.title()))
                || value().today().openTasks.stream().anyMatch(item -> "Gemeinsame Wahrheit".equals(item.row.title)));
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
        return newViewModel(handle, worker, calendar);
    }

    private TodayViewModel newViewModel(SavedStateHandle handle, AbstractExecutorService worker,
                                       CalendarDataSource calendar) {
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
        return new AppShellViewModel(new AppAppearance(preferences, clockInvalidations, invalidationSource),
                logger, handle, new DirectExecutor(), Runnable::run);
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
        return new TaskManagementViewModel(tasks.catalog.loadTaskCatalog, tasks.catalog.definitions, tasks.catalog.moveScheduleEntry,
                tasks.catalog.transferTaskSteps,
                new AndroidUiTextProvider(context), handle, new DirectExecutor(),
                invalidationSource, Runnable::run, navigator, list);
    }

    private TaskEditorViewModel newEditorViewModel(SavedStateHandle handle,
                                                    AbstractExecutorService worker) {
        return new TaskEditorViewModel(tasks.catalog, tasks.currentDay(() -> { }), clock, logger,
                new AndroidUiTextProvider(context), handle, worker, sessionDirectory());
    }

    private java.io.File sessionDirectory() {
        return new java.io.File(context.getNoBackupFilesDir(), "task-editor");
    }

    private ClockInvalidationSource newClockInvalidations() {
        return TestClockSignals.utc(clock, observer -> {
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

    private void editorInput(TaskEditorAction action) {
        editorCallback().accept(action);
    }

    /** Captures the same owner/session once, like an already rendered view callback. */
    private java.util.function.Consumer<TaskEditorAction> editorCallback() {
        TaskEditorViewModel owner = editorViewModel;
        long generation = owner.state().getValue().inputGeneration;
        return action -> owner.dispatch(TaskEditorAction.input(generation, action));
    }

    private void createEditorDraft(String title) {
        editorViewModel.dispatch(TaskEditorAction.openNew());
        editorInput(TaskEditorAction.title(title));
    }

    private String addEditorStep(String title) {
        editorInput(TaskEditorAction.addStep());
        String id = editorValue().navigation.expandedStepId;
        editorInput(TaskEditorAction.changeStep(id, EditorStepChange.title(title)));
        return id;
    }

    private static RewardReceipt rewardReceipt(String id) {
        RewardBooking booking = new RewardBooking(id, id, "occurrence-" + id, null,
                "owner-" + id, RewardBooking.Kind.SINGLE_COMPLETION,
                RewardBooking.Target.VESSEL, 1, 0, TODAY, null);
        return RewardReceipt.of(booking);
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
