package de.thonktank.autosecretary;

import static org.junit.Assert.*;
import android.content.Context;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Looper;
import androidx.lifecycle.SavedStateHandle;
import de.thonktank.autosecretary.calendar.*;
import de.thonktank.autosecretary.data.observable.*;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.*;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.presentation.today.*;
import java.util.concurrent.*;
import org.robolectric.shadows.ShadowLooper;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.data.local.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.*;
import de.thonktank.autosecretary.editor.EditorStepChange;
import de.thonktank.autosecretary.presentation.today.StepEditDraft;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class StepQuickEditRobolectricTest {
    private AppDatabase db;
    private ApplicationUseCaseComposition cases;
    private RoomRepositoryFixture repository;
    private int sequence;
    private TodayViewModel model;
    private PresentationInvalidationSource invalidations;
    private String execution, source;
    private final Clock clock = new Clock() {
        public LocalDate today() { return LocalDate.of(2026, 10, 15); }
        public LocalTime time() { return LocalTime.NOON; }
    };

    @Before public void setup() {
        Context context = ApplicationProvider.getApplicationContext();
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(db);
        cases = new ApplicationUseCaseComposition(db, clock, () -> "quick-" + (++sequence), ComboPolicySource.defaults());
    }
    @After public void close() {
        if (model != null) model.onCleared();
        if (invalidations != null) invalidations.close();
        db.close();
    }

    @Test public void unbegunEditChangesEveryFieldWithoutChangingTaskOtherExecutionOrHistory() {
        TaskId task = seed();
        OccurrenceStep first = repository.steps.findOccurrenceStep(execution);
        repository.steps.insertOccurrenceSteps(List.of(OccurrenceStep.rehydrate("other", first.occurrenceId,
                1, "Andere Ausführung", false, first.prescription, "Unverändert", List.of(), source,
                "other-combo", null, CarryForwardReason.NONE)));
        List<String> before = snapshot("tasks", "task_schedule_entries", "stats", "reward_bookings", "timer_sessions");
        EditableStep opened = cases.today.editStep.load(execution);
        TaskStepDefinition desired = definition(opened.definition(), "Neu", StepAmount.setsReps(4, 9),
                RestTimerPolicy.custom(90), "", 0, 3);
        assertFalse(cases.today.editStep.save(execution, opened.definition(), desired));
        TaskStepTemplate template = repository.findTemplate(source);
        assertEquals("Neu", template.text); assertEquals("", template.note);
        assertEquals(3, template.intervalDays); assertEquals(0, template.weekdayMask);
        assertEquals(desired.prescription, template.prescription);
        OccurrenceStep changed = repository.steps.findOccurrenceStep(execution);
        assertEquals("Neu", changed.text); assertEquals("", changed.note);
        assertEquals(desired.prescription, changed.prescription); assertFalse(changed.done);
        assertEquals("Andere Ausführung", repository.steps.findOccurrenceStep("other").text);
        assertEquals(first.prescription, repository.steps.findOccurrenceStep("other").prescription);
        assertEquals(before, snapshot("tasks", "task_schedule_entries", "stats", "reward_bookings", "timer_sessions"));
    }

    @Test public void amountChangePreservesIndependentPausesAndClearsObsoleteColumns() {
        seed();
        var original = cases.today.editStep.load(execution).definition();
        var sql = db.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrence_steps SET restTimerMode='CUSTOM',restTimerSeconds=45");
        sql.execSQL("UPDATE task_steps SET restTimerMode='CUSTOM',restTimerSeconds=90");
        var sets = definition(original, original.text, StepAmount.setsReps(5, 8),
                original.prescription.rest, original.note, 0, 0);
        assertFalse(cases.today.editStep.save(execution, original, sets));
        assertEquals(new StepPrescription(sets.prescription.amount, RestTimerPolicy.custom(45)),
                repository.steps.findOccurrenceStep(execution).prescription);
        assertEquals(new StepPrescription(sets.prescription.amount, RestTimerPolicy.custom(90)),
                repository.findTemplate(source).prescription);

        var current = cases.today.editStep.load(execution).definition();
        var duration = definition(current, current.text, StepAmount.duration(30),
                RestTimerPolicy.off(), current.note, 0, 0);
        cases.today.editStep.save(execution, current, duration);
        for (String table : List.of("occurrence_steps", "task_steps"))
            assertEquals("1", value("SELECT COUNT(*) FROM " + table + " WHERE plannedSets IS NULL AND "
                    + "plannedReps IS NULL AND plannedDurationSeconds=30 AND restTimerMode='OFF' AND restTimerSeconds IS NULL"));
    }

    @Test public void newlyPausedTimerOnAnotherOfferProtectsTheEntireRuntimeStep() {
        seedFlow();
        cases.today.materializeDue.execute();
        cases.flows.startFlowCandidate.execute(value("SELECT id FROM flow_candidates LIMIT 1"), null);
        String runtime = value("SELECT id FROM flow_run_steps WHERE state='AVAILABLE'");
        String selected = value("SELECT id FROM occurrence_steps WHERE flowRunStepId='" + runtime + "'");
        var opened = cases.today.editStep.load(selected);
        assertFalse(opened.prescriptionProtected);
        var other = db.steps().occurrenceStep(selected);
        other.id = "second-offer";
        db.steps().insertOccurrenceSteps(List.of(other));
        db.timers().put(new TimerSessionEntity("timer", other.id, "Pause", "REST", "PAUSED",
                60, 32000, 90000, 120000, 1234, false, 7));
        assertTrue(cases.today.editStep.load(runtime).prescriptionProtected);
        assertTrue(cases.today.editStep.save(selected, opened.definition(),
                definition(opened.definition(), "Neu", StepAmount.duration(20), RestTimerPolicy.off(), "", 0, 0)));
        assertEquals(StepAmount.duration(20), repository.findTemplate(opened.source.id).prescription.amount);
        assertEquals("NONE", db.stepEdits().graphStep(runtime).amountKind);
        for (String id : List.of(selected, other.id)) {
            assertEquals("NONE", db.steps().occurrenceStep(id).amountKind);
            assertEquals("Neu", db.steps().occurrenceStep(id).text);
        }
    }

    @Test public void removalRefusesUnrelatedTemplatesArchivedTasksAndLinkedRuntimeIdentities() {
        TaskId task = seed();
        String id = execution;
        String template = source;
        seedFlow();
        var sql = db.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrence_steps SET sourceTemplateId=? WHERE id=?", new Object[]{source, id});
        assertEquals(RemoveTodayStep.Result.UNAVAILABLE, cases.today.removeTodayStep.execute(id));
        sql.execSQL("UPDATE occurrence_steps SET sourceTemplateId=?,flowRunStepId='absent' WHERE id=?",
                new Object[]{template, id});
        assertEquals(RemoveTodayStep.Result.UNAVAILABLE, cases.today.removeTodayStep.execute(id));
        sql.execSQL("UPDATE occurrence_steps SET flowRunStepId=NULL WHERE id=?", new Object[]{id});
        sql.execSQL("UPDATE tasks SET archived=1 WHERE id=?", new Object[]{task.value});
        assertEquals(RemoveTodayStep.Result.UNAVAILABLE, cases.today.removeTodayStep.execute(id));
        assertNotNull(db.stepTemplates().template(template));
        assertNotNull(db.stepTemplates().template(source));
        assertNotNull(db.steps().occurrenceStep(id));
    }

    @Test public void progressArrivingAfterOpenDefersPrescriptionAndKeepsEarnedHistory() {
        seed();
        EditableStep opened = cases.today.editStep.load(execution);
        assertFalse(opened.prescriptionProtected);
        cases.today.steps.recordSetResult(execution, new SetResult(10));
        List<String> before = snapshot("repetition_results", "reward_bookings", "stats", "combo_progress");
        assertTrue(cases.today.editStep.save(execution, opened.definition(),
                definition(opened.definition(), "Neu", StepAmount.duration(75), RestTimerPolicy.off(), "Neue Notiz", 0, 0)));
        OccurrenceStep changed = repository.steps.findOccurrenceStep(execution);
        assertEquals(StepAmount.setsReps(3, 12), changed.prescription.amount);
        assertEquals("Neu", changed.text); assertEquals("Neue Notiz", changed.note);
        assertEquals(List.of(10), changed.repetitionProgress.repetitions());
        assertEquals(StepAmount.duration(75), repository.findTemplate(source).prescription.amount);
        assertEquals(before, snapshot("repetition_results", "reward_bookings", "stats", "combo_progress"));
    }

    @Test public void completedExecutionKeepsItsCompletionAndPrescription() {
        seed(); cases.today.steps.finishStepForToday(execution);
        EditableStep opened = cases.today.editStep.load(execution);
        assertTrue(opened.prescriptionProtected);
        assertTrue(cases.today.editStep.save(execution, opened.definition(),
                definition(opened.definition(), "Erledigt", StepAmount.none(), RestTimerPolicy.off(), "", 0, 0)));
        OccurrenceStep changed = repository.steps.findOccurrenceStep(execution);
        assertTrue(changed.done); assertEquals(StepAmount.setsReps(3, 12), changed.prescription.amount);
    }

    @Test public void runningPausedAndFinishedTimersAreNeverRewritten() {
        seed();
        for (String state : List.of("RUNNING", "PAUSED", "FINISHED")) {
            db.timers().put(new TimerSessionEntity("timer", execution, "Rudern", "REST", state,
                    60, 32000, 90000, 120000, 1234, false, 7));
            EditableStep opened = cases.today.editStep.load(execution);
            List<String> before = snapshot("timer_sessions");
            assertTrue(opened.prescriptionProtected);
            TaskStepDefinition desired = definition(opened.definition(), "Timer-Schritt", StepAmount.setsReps(4, 8),
                    RestTimerPolicy.custom(90), state, 0, 0);
            // Ensure a new prescription change on every iteration.
            desired = definition(desired, desired.text, StepAmount.setsReps(4 + state.length(), 8),
                    RestTimerPolicy.custom(90 + state.length()), state, 0, 0);
            assertTrue(cases.today.editStep.save(execution, opened.definition(), desired));
            assertEquals(before, snapshot("timer_sessions"));
            assertEquals(StepAmount.setsReps(3, 12), repository.steps.findOccurrenceStep(execution).prescription.amount);
        }
    }

    @Test public void flowCandidateEditsTemplateWithoutCreatingRunOrOccurrence() {
        TaskId task = seedFlow();
        EditableStep opened = cases.today.editStep.load(source);
        assertFalse(cases.today.editStep.save(source, opened.definition(),
                definition(opened.definition(), "Start neu", StepAmount.duration(30), RestTimerPolicy.off(), "", 0, 0)));
        assertEquals("Start neu", repository.findTemplate(source).text);
        assertEquals(0, count("step_flow_runs")); assertEquals(0, count("occurrence_steps"));
        repository.transactions.inTransaction(() -> {
            assertEquals("Start neu", repository.graphDefinitions.find(task).nodes.get(source).title);
            return null;
        });
    }

    @Test public void availableFlowStepChangesLinkedSnapshotAndExecutionWithoutMovingRuntime() {
        TaskId task = seedFlow();
        cases.today.materializeDue.execute();
        String candidate = value("SELECT id FROM flow_candidates WHERE taskId='" + task.value + "'");
        cases.flows.startFlowCandidate.execute(candidate, null);
        String runtime = value("SELECT id FROM flow_run_steps WHERE state='AVAILABLE'");
        assertNotNull(runtime);
        String target = value("SELECT id FROM occurrence_steps WHERE flowRunStepId='" + runtime + "'");
        EditableStep opened = cases.today.editStep.load(target == null ? runtime : target);
        List<String> before = runtimeState();
        assertFalse(opened.prescriptionProtected);
        assertFalse(cases.today.editStep.save(opened.id, opened.definition(),
                definition(opened.definition(), "Folge neu", StepAmount.duration(45), RestTimerPolicy.off(), "Neu", 0, 0)));
        assertEquals("Folge neu", value("SELECT text FROM flow_run_steps WHERE id='" + runtime + "'"));
        assertEquals("45", value("SELECT plannedDurationSeconds FROM flow_run_steps WHERE id='" + runtime + "'"));
        if (target != null) assertEquals(StepAmount.duration(45), repository.steps.findOccurrenceStep(target).prescription.amount);
        assertEquals(before, runtimeState());
    }

    @Test public void editingActedFlowStepPreservesItsFrozenRuntimePrescription() {
        seedFlow(); cases.today.materializeDue.execute();
        String candidate = value("SELECT id FROM flow_candidates LIMIT 1");
        cases.flows.startFlowCandidate.execute(candidate, null);
        String runtime = value("SELECT id FROM flow_run_steps WHERE state='DONE' LIMIT 1");
        EditableStep opened = cases.today.editStep.load(runtime);
        List<String> before = runtimeState();
        assertTrue(cases.today.editStep.save(runtime, opened.definition(),
                definition(opened.definition(), "Start neu", StepAmount.duration(20), RestTimerPolicy.off(), "Notiz", 0, 0)));
        assertEquals("NONE", value("SELECT amountKind FROM flow_run_steps WHERE id='" + runtime + "'"));
        assertEquals("Start neu", value("SELECT text FROM flow_run_steps WHERE id='" + runtime + "'"));
        assertEquals(before, runtimeState());
    }

    @Test public void editActionFallsBackForCompletedOrphanAndSavesOnlyItsNote() {
        seed();
        cases.today.steps.recordSetResult(execution, new SetResult(10));
        cases.today.steps.finishStepForToday(execution);
        db.stepTemplates().deleteTemplate(source);
        assertThrows(IllegalArgumentException.class, () -> cases.today.editStep.load(execution));
        OccurrenceStep before = repository.steps.findOccurrenceStep(execution);
        mount(new SavedStateHandle()); idle();
        List<String> history = snapshot("repetition_results", "reward_bookings",
                "stats", "combo_progress", "timer_sessions");
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        assertNull(stepDraft());
        StepNoteDraft note = noteDraft();
        assertNotNull(note); assertEquals(before.note, note.text);
        model.changeStepNote("Nur Notiz\nErledigt mit 40 kg");
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(0, count("task_steps"));
        OccurrenceStep after = repository.steps.findOccurrenceStep(execution);
        assertEquals("Nur Notiz\nErledigt mit 40 kg", after.note);
        assertEquals(before.done, after.done);
        assertEquals(before.prescription, after.prescription);
        assertEquals(history, snapshot("repetition_results", "reward_bookings",
                "stats", "combo_progress", "timer_sessions"));
    }

    @Test public void orphanNoteFallbackRestoresDraftAndCancelKeepsStoredNote() {
        seed(); db.stepTemplates().deleteTemplate(source);
        SavedStateHandle handle = new SavedStateHandle(); mount(handle);
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        assertNotNull(noteDraft());
        model.changeStepNote("Ungespeicherte Notiz");
        Map<String, Object> persisted = new HashMap<>();
        for (String key : handle.keys()) persisted.put(key, handle.get(key));
        model.onCleared(); invalidations.close();
        mount(new SavedStateHandle(persisted));
        assertEquals("Ungespeicherte Notiz", noteDraft().text);
        model.cancelStepDialog();
        assertNull(model.state().getValue().stepDialog);
        assertEquals("40 kg", repository.steps.findOccurrenceStep(execution).note);
        assertEquals(0, count("task_steps"));
    }

    @Test public void legacyNoteBundleForLinkedStepRestoresWithoutUpgradingOrWriting() {
        assertLegacyNoteRestoration(false);
    }

    @Test public void legacyNoteBundleForOrphanRestoresWithoutCreatingItsSourceOrWriting() {
        assertLegacyNoteRestoration(true);
    }

    private void assertLegacyNoteRestoration(boolean orphan) {
        seed();
        if (orphan) db.stepTemplates().deleteTemplate(source);
        List<String> before = snapshot("tasks", "task_steps", "occurrence_steps", "repetition_results",
                "reward_bookings", "stats", "combo_progress", "timer_sessions");
        // This is the old on-device payload, not a round trip through today's serializer.
        Bundle note = new Bundle();
        note.putString("id", execution);
        note.putString("text", "Ungespeichert\n42 kg");
        note.putString("error", "Vorheriger Schreibfehler");
        note.putBoolean("saving", true);
        Bundle dialog = new Bundle();
        dialog.putBundle("note", note);
        SavedStateHandle handle = new SavedStateHandle(Map.of("today.stepDialog", dialog));

        mount(handle); idle();

        StepNoteDraft restored = noteDraft();
        assertNotNull(restored);
        assertNull(stepDraft());
        assertEquals(execution, restored.id);
        assertEquals("Ungespeichert\n42 kg", restored.text);
        assertEquals("Vorheriger Schreibfehler", restored.error);
        assertFalse(restored.saving);
        assertEquals(before, snapshot("tasks", "task_steps", "occurrence_steps", "repetition_results",
                "reward_bookings", "stats", "combo_progress", "timer_sessions"));

        model.cancelStepDialog();
        assertNull(model.state().getValue().stepDialog);
        assertNull(handle.get("today.stepDialog"));
        assertEquals(before, snapshot("tasks", "task_steps", "occurrence_steps", "repetition_results",
                "reward_bookings", "stats", "combo_progress", "timer_sessions"));
    }

    @Test public void missingStepActionReportsErrorWithoutOpeningNote() {
        seed(); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep("missing")); idle();
        assertNull(model.state().getValue().stepDialog);
        TodayRequest error = model.state().getValue().firstRequest();
        assertNotNull(error); assertEquals(TodayRequest.Kind.ERROR, error.kind);
        assertEquals("Der Schritt ist nicht mehr vorhanden.", error.message);
    }

    @Test public void invalidStoredStepIsAnErrorRatherThanAnOrphanFallback() {
        seed(); mount(new SavedStateHandle());
        db.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE task_steps SET amountKind='BROKEN' WHERE id=?", new Object[]{source});
        // The note lookup still works: a catch-all fallback would incorrectly open it.
        assertEquals("40 kg", cases.today.editStepNote.load(execution).note);
        List<String> before = snapshot("task_steps", "occurrence_steps");
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        assertNull(model.state().getValue().stepDialog);
        assertTrue(model.state().getValue().requests.stream().anyMatch(request ->
                request.kind == TodayRequest.Kind.ERROR
                        && request.message.contains("Unsupported step amount: BROKEN")));
        assertEquals(before, snapshot("task_steps", "occurrence_steps"));
    }

    @Test public void orphanNoteStorageFailureKeepsDraftAndCanBeRetried() {
        seed(); db.stepTemplates().deleteTemplate(source); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        model.changeStepNote("Noch offen");
        db.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_orphan_note BEFORE UPDATE OF note ON occurrence_steps "
                        + "BEGIN SELECT RAISE(ABORT,'injected'); END");
        model.saveStepDialog(); idle();
        StepNoteDraft failed = noteDraft();
        assertNotNull(failed); assertFalse(failed.saving);
        assertFalse(failed.error.isEmpty()); assertEquals("Noch offen", failed.text);
        assertEquals("40 kg", repository.steps.findOccurrenceStep(execution).note);
        db.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_orphan_note");
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals("Noch offen", repository.steps.findOccurrenceStep(execution).note);
        assertEquals(0, count("task_steps"));
    }

    @Test public void disappearedTargetFailsWithoutChangingItsSource() {
        seed(); EditableStep opened = cases.today.editStep.load(execution);
        db.steps().deleteOccurrenceStep(execution);
        List<String> before = snapshot("task_steps");
        assertThrows(IllegalArgumentException.class, () -> cases.today.editStep.save(execution, opened.definition(),
                definition(opened.definition(), "Verloren", StepAmount.none(), RestTimerPolicy.off(), "", 0, 0)));
        assertEquals(before, snapshot("task_steps"));
    }

    @Test public void executionWriteFailureRollsBackTemplateEdit() {
        seed(); EditableStep opened = cases.today.editStep.load(execution);
        List<String> before = snapshot("task_steps", "occurrence_steps");
        db.getOpenHelper().getWritableDatabase().execSQL("CREATE TRIGGER reject_edit BEFORE UPDATE OF text ON occurrence_steps BEGIN SELECT RAISE(ABORT,'injected'); END");
        assertThrows(RuntimeException.class, () -> cases.today.editStep.save(execution, opened.definition(),
                definition(opened.definition(), "Nicht speichern", StepAmount.none(), RestTimerPolicy.off(), "", 0, 0)));
        assertEquals(before, snapshot("task_steps", "occurrence_steps"));
    }

    @Test public void untouchedFieldsRetainConcurrentChanges() {
        seed(); EditableStep opened = cases.today.editStep.load(execution);
        cases.today.editStepNote.save(execution, "Zwischenzeitliche Notiz");
        TaskStepDefinition desired = definition(opened.definition(), "Neuer Name", opened.source.prescription.amount,
                opened.source.prescription.rest, opened.note, 0, 0);
        cases.today.editStep.save(execution, opened.definition(), desired);
        assertEquals("Zwischenzeitliche Notiz", repository.steps.findOccurrenceStep(execution).note);
        assertEquals("Zwischenzeitliche Notiz", repository.findTemplate(source).note);
    }

    @Test public void savedDraftKeepsBaselineInvalidInputsAndNeverRestoresSaving() {
        seed(); StepEditDraft opened = StepEditDraft.from(cases.today.editStep.load(execution));
        EditorStepState invalid = opened.step.withText("").withIntervalDays(null).withAmount(StepAmount.duration(0));
        StepEditDraft changed = opened.change(invalid).status("Fehler", true);
        Bundle bundle = changed.saved();
        StepEditDraft restored = StepEditDraft.restore(bundle);
        assertEquals(opened.original, restored.original); assertEquals(invalid, restored.step);
        assertFalse(restored.saving); assertTrue(restored.validated);
        assertEquals(3, StepEditorValidator.issues(restored.step, true).size());
        assertEquals(2, StepEditorValidator.issues(restored.step, false).size());
        assertEquals("Fehler", restored.error);
    }

    @Test public void todayOwnerValidatesSavesAndKeepsDraftAcrossOtherScreenUpdates() {
        seed(); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        StepEditDraft draft = stepDraft();
        assertNotNull(draft);
        changeStep(draft, EditorStepChange.title(""));
        model.saveStepDialog(); idle();
        assertTrue(stepDraft().validated);
        assertFalse(stepDraft().saving);
        assertEquals("Rudern", repository.findTemplate(source).text);
        changeStep(draft, EditorStepChange.title("Owner gespeichert"));
        model.saveStepDialog(); idle();
        assertNull(stepDraft());
        assertEquals("Owner gespeichert", repository.findTemplate(source).text);
        assertEquals("Owner gespeichert", repository.steps.findOccurrenceStep(execution).text);
    }

    @Test public void fieldEventsFromOneRenderedDraftComposeBeforeSavingTheCurrentOwnerState() {
        seed(); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        StepEditDraft rendered = stepDraft();
        List<String> before = snapshot("task_steps", "occurrence_steps");

        // Every callback retains the same rendered identities. No new render is needed to merge fields.
        changeStep(rendered, EditorStepChange.title("Vier Sätze"), EditorStepChange.note("Neue Notiz"),
                EditorStepChange.sets(4), EditorStepChange.setRepetitions(8),
                EditorStepChange.restMode(RestTimerPolicy.Mode.CUSTOM),
                EditorStepChange.restMinutes(2), EditorStepChange.restSeconds(15),
                EditorStepChange.cadence(StepCadenceMode.WEEKDAYS),
                EditorStepChange.toggleWeekday(2), EditorStepChange.toggleWeekday(4));

        assertEquals(rendered.original, stepDraft().original);
        assertEquals(before, snapshot("task_steps", "occurrence_steps"));
        model.saveStepDialog(); idle();

        assertNull(stepDraft());
        TaskStepTemplate saved = repository.findTemplate(source);
        assertEquals("Vier Sätze", saved.text);
        assertEquals("Neue Notiz", saved.note);
        assertEquals(StepAmount.setsReps(4, 8), saved.prescription.amount);
        assertEquals(RestTimerPolicy.custom(135), saved.prescription.rest);
        assertEquals(7, saved.weekdayMask);
        OccurrenceStep snapshot = repository.steps.findOccurrenceStep(execution);
        assertEquals(saved.text, snapshot.text);
        assertEquals(saved.note, snapshot.note);
        assertEquals(saved.prescription, snapshot.prescription);
    }

    private void seedWithSibling() {
        seed();
        OccurrenceStep first = repository.steps.findOccurrenceStep(execution);
        repository.steps.insertOccurrenceSteps(List.of(OccurrenceStep.rehydrate("other", first.occurrenceId,
                1, "Andere Ausführung", false, first.prescription, "Andere Notiz", List.of(), source,
                "other-combo", null, CarryForwardReason.NONE)));
    }

    @Test public void normalNoteUpdatesOnlySelectedExecutionAndSharedTemplate() {
        seedWithSibling();
        cases.today.editStepNote.save("other", "42 kg");
        assertEquals("42 kg", repository.steps.findOccurrenceStep("other").note);
        assertEquals("42 kg", repository.findTemplate(source).note);
        assertEquals("40 kg", repository.steps.findOccurrenceStep(execution).note);
    }

    @Test public void lateNoteInputAfterDialogSwitchChangesTheCurrentDraft() {
        seedWithSibling();
        db.stepTemplates().deleteTemplate(source);
        SavedStateHandle handle = new SavedStateHandle();
        mount(handle);
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        assertEquals(execution, noteDraft().id);
        Runnable lateInput = () -> model.changeStepNote("Späte Eingabe");
        model.cancelStepDialog();
        model.dispatch(new TodayAction.EditStep("other")); idle();
        assertEquals("Andere Notiz", noteDraft().text);

        lateInput.run();

        assertEquals("other", noteDraft().id);
        assertEquals("Späte Eingabe", noteDraft().text);
        Bundle dialog = handle.get("today.stepDialog");
        assertEquals("other", dialog.getBundle("note").getString("id"));
        assertEquals("Späte Eingabe", dialog.getBundle("note").getString("text"));
        assertEquals("Andere Notiz", repository.steps.findOccurrenceStep("other").note);
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals("Späte Eingabe", repository.steps.findOccurrenceStep("other").note);
        assertEquals("40 kg", repository.steps.findOccurrenceStep(execution).note);
        assertEquals(0, count("task_steps"));
    }

    @Test public void oldDialogFieldEventCannotChangeAnotherExecutionOfTheSameSource() {
        seedWithSibling();
        mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        StepEditDraft old = stepDraft();
        model.cancelStepDialog();
        model.dispatch(new TodayAction.EditStep("other")); idle();
        StepEditDraft current = stepDraft();
        assertEquals(old.step.id, current.step.id);
        assertNotEquals(old.id, current.id);

        changeStep(old, EditorStepChange.title("Veraltete Eingabe"), EditorStepChange.note("Falsch"));

        assertSame(current, stepDraft());
        assertEquals("Andere Ausführung", stepDraft().step.text);
        assertEquals("Andere Notiz", stepDraft().step.note);
        assertEquals("Rudern", repository.findTemplate(source).text);
    }

    @Test public void oldAmountFieldEventsDoNotUndoTheCurrentSelectionOrOtherDraftFields() {
        seed(); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        StepEditDraft rendered = stepDraft();

        changeStep(rendered, EditorStepChange.note("Behalten"),
                EditorStepChange.amountKind(StepAmountKind.DURATION),
                EditorStepChange.durationMinutes(2), EditorStepChange.durationSeconds(10),
                EditorStepChange.sets(99), EditorStepChange.restMode(RestTimerPolicy.Mode.CUSTOM),
                EditorStepChange.restSeconds(45));
        model.saveStepDialog(); idle();

        TaskStepTemplate saved = repository.findTemplate(source);
        assertEquals("Behalten", saved.note);
        assertEquals(StepAmount.duration(130), saved.prescription.amount);
        assertEquals(RestTimerPolicy.off(), saved.prescription.rest);
    }

    @Test public void restoredOwnerKeepsUnsavedDraftAndCancelWritesNothing() {
        seed(); SavedStateHandle handle = new SavedStateHandle(); mount(handle);
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        changeStep(stepDraft(), EditorStepChange.title("Entwurf"));
        Map<String, Object> persisted = new HashMap<>();
        for (String key : handle.keys()) persisted.put(key, handle.get(key));
        model.onCleared(); invalidations.close();
        mount(new SavedStateHandle(persisted));
        assertEquals("Entwurf", stepDraft().step.text);
        model.cancelStepDialog();
        assertNull(stepDraft());
        assertEquals("Rudern", repository.findTemplate(source).text);
    }

    @Test public void failedSaveLeavesEditableDraftOpen() {
        seed(); mount(new SavedStateHandle());
        model.dispatch(new TodayAction.EditStep(execution)); idle();
        changeStep(stepDraft(), EditorStepChange.title("Noch offen"), EditorStepChange.note("Auch ungespeichert"));
        db.stepTemplates().deleteTemplate(source);
        model.saveStepDialog(); idle();
        StepEditDraft draft = stepDraft();
        assertNotNull(draft); assertFalse(draft.saving);
        assertFalse(draft.error.isEmpty()); assertEquals("Noch offen", draft.step.text);
        assertEquals("Auch ungespeichert", draft.step.note);
        assertEquals("40 kg", repository.steps.findOccurrenceStep(execution).note);
        assertNull(noteDraft());
        model.cancelStepDialog();
    }

    @Test public void invalidDraftCannotCrossTheDomainSaveBoundary() {
        seed(); EditorStepState step = StepEditDraft.from(cases.today.editStep.load(execution)).step;
        EditorStepState invalid = step.withAmount(StepAmount.setsReps(0, 12));
        assertThrows(IllegalArgumentException.class, () -> invalid.definition(0, false));
        assertThrows(IllegalArgumentException.class, () -> new TaskStepDefinition(source, 0, "Invalid", 0, 0,
                invalid.prescription, "", StepActivationKind.SCHEDULED));
        assertEquals(invalid, EditorStepState.fromBundle(invalid.toBundle()));
    }

    @Test public void createOwnerSharesValidationAndSavesTheCompleteStepOnlyOnConfirmation() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        mount(new SavedStateHandle());
        List<String> before = snapshot("task_steps", "occurrence_steps", "task_write_receipts");
        model.dispatch(new TodayAction.CreateStep(occurrence)); idle();
        StepCreateDraft opened = createDraft();
        assertNotNull(opened);
        assertTrue(opened.step.isDraftIdentity());
        assertTrue(opened.showCadence());
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));

        changeStep(opened, EditorStepChange.title(" "), EditorStepChange.cadence(StepCadenceMode.INTERVAL),
                EditorStepChange.intervalDays(null), EditorStepChange.amountKind(StepAmountKind.SETS_REPS),
                EditorStepChange.sets(0));
        model.saveStepDialog(); idle();
        StepCreateDraft invalid = createDraft();
        assertTrue(invalid.validated);
        assertFalse(invalid.saving);
        assertEquals(3, StepEditorValidator.issues(invalid.step, invalid.showCadence()).size());
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));

        String title = "Ein langer neuer Schritt mit denselben Feldregeln wie im Aufgabeneditor, vollständig erhalten";
        EditorStepState desired = opened.step.withText(title).withIntervalDays(3)
                .withAmount(StepAmount.setsReps(4, 9)).withRestTimerPolicy(RestTimerPolicy.custom(90))
                .withNote("Mehrzeilige\nNotiz");
        changeStep(opened, EditorStepChange.title(title), EditorStepChange.intervalDays(3),
                EditorStepChange.sets(4), EditorStepChange.setRepetitions(9),
                EditorStepChange.restMode(RestTimerPolicy.Mode.CUSTOM), EditorStepChange.restSeconds(30),
                EditorStepChange.note("Mehrzeilige\nNotiz"));
        model.saveStepDialog();
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(2, repository.stepTemplates.templates(task).size());
        assertEquals(2, repository.steps.occurrenceSteps(occurrence).size());
        TaskStepTemplate added = repository.stepTemplates.templates(task).get(1);
        OccurrenceStep snapshot = repository.steps.occurrenceSteps(occurrence).get(1);
        assertEquals(title, added.text);
        assertEquals(desired.note, added.note);
        assertEquals(desired.prescription, added.prescription);
        assertEquals(3, added.intervalDays);
        assertEquals(added.id, snapshot.sourceTemplateId);
        assertEquals(desired.prescription, snapshot.prescription);
        assertEquals(desired.note, snapshot.note);
        assertTrue(cases.today.addTodayStep.wasApplied(opened.requestId));
    }

    @Test public void cancelingCreationWritesNothingAndAnotherCreationGetsANewRequest() {
        seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        mount(new SavedStateHandle());
        List<String> before = snapshot("task_steps", "occurrence_steps", "task_write_receipts");
        model.dispatch(new TodayAction.CreateStep(occurrence)); idle();
        StepCreateDraft opened = createDraft();
        changeStep(opened, EditorStepChange.title("Verworfen"), EditorStepChange.note("Nicht speichern"));
        model.cancelStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));
        model.dispatch(new TodayAction.CreateStep(occurrence)); idle();
        assertNotEquals(opened.requestId, createDraft().requestId);
        assertNotEquals(opened.step.id, createDraft().step.id);
        changeStep(opened, EditorStepChange.title("Verspätete Eingabe aus dem verworfenen Dialog"));
        assertEquals("", createDraft().step.text);
    }

    @Test public void createStorageFailureKeepsTheWholeDraftAndRetryCommitsItOnce() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        mount(new SavedStateHandle());
        model.dispatch(new TodayAction.CreateStep(occurrence)); idle();
        StepCreateDraft opened = createDraft();
        EditorStepState desired = opened.step.withText("Erneut versuchen").withNote("Entwurf behalten")
                .withAmount(StepAmount.duration(75));
        changeStep(opened, EditorStepChange.title("Erneut versuchen"), EditorStepChange.note("Entwurf behalten"),
                EditorStepChange.amountKind(StepAmountKind.DURATION),
                EditorStepChange.durationMinutes(1), EditorStepChange.durationSeconds(15));
        db.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_create BEFORE INSERT ON occurrence_steps "
                        + "BEGIN SELECT RAISE(ABORT,'injected'); END");
        model.saveStepDialog(); idle();
        StepCreateDraft failed = createDraft();
        assertEquals(desired, failed.step);
        assertEquals(opened.requestId, failed.requestId);
        assertTrue(failed.editable());
        assertFalse(failed.error.isEmpty());
        assertEquals(1, repository.stepTemplates.templates(task).size());
        assertFalse(cases.today.addTodayStep.wasApplied(opened.requestId));

        db.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_create");
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(2, repository.stepTemplates.templates(task).size());
        assertEquals(desired.prescription, repository.steps.occurrenceSteps(occurrence).get(1).prescription);
        assertTrue(cases.today.addTodayStep.wasApplied(opened.requestId));
    }

    @Test public void closingTheTargetDuringCreationKeepsTheDraftWithoutRecreatingAnExecution() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        mount(new SavedStateHandle());
        model.dispatch(new TodayAction.CreateStep(occurrence)); idle();
        changeStep(createDraft(), EditorStepChange.title("Noch nicht speichern"));
        cases.today.occurrences.completeOccurrence(occurrence);
        List<String> before = snapshot("task_steps", "occurrence_steps", "occurrences", "task_write_receipts");
        model.saveStepDialog(); idle();
        assertEquals("Noch nicht speichern", createDraft().step.text);
        assertTrue(createDraft().editable());
        assertFalse(createDraft().error.isEmpty());
        assertEquals(1, repository.stepTemplates.templates(task).size());
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "occurrences", "task_write_receipts"));
    }

    @Test public void creatingAfterFocusChangesStillWritesOnlyToTheOriginallySelectedOccurrence() {
        TaskId first = seed();
        String firstOccurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        TaskId second = cases.catalog.definitions.create(new TaskDefinition("Andere Aufgabe", null,
                TaskSlot.MIDDAY, Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of()));
        cases.today.materializeDue.execute();
        mount(new SavedStateHandle());
        TaskActionTarget firstTarget = model.state().getValue().today().openTasks.stream()
                .filter(item -> item.row.actionTarget.taskId.equals(first.value))
                .findFirst().orElseThrow().row.actionTarget;
        TaskActionTarget secondTarget = model.state().getValue().today().openTasks.stream()
                .filter(item -> item.row.actionTarget.taskId.equals(second.value))
                .findFirst().orElseThrow().row.actionTarget;
        model.dispatch(new TodayAction.SelectTask(firstTarget.item));
        assertEquals(firstOccurrence, model.state().getValue().today().focus.itemId());
        model.dispatch(new TodayAction.CreateStep(firstOccurrence)); idle();
        changeStep(createDraft(), EditorStepChange.title("Bleibt bei der ersten Aufgabe"));

        model.dispatch(new TodayAction.SelectTask(secondTarget.item));
        assertEquals(secondTarget.item.id, model.state().getValue().today().focus.itemId());
        assertEquals(firstOccurrence, createDraft().occurrenceId);
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(2, repository.stepTemplates.templates(first).size());
        assertEquals("Bleibt bei der ersten Aufgabe",
                repository.steps.occurrenceSteps(firstOccurrence).get(1).text);
        assertTrue(repository.stepTemplates.templates(second).isEmpty());
        assertTrue(repository.steps.occurrenceSteps(secondTarget.item.id).isEmpty());
    }

    @Test public void restoredCreationChecksItsReceiptBeforeEditingAndNeverAutomaticallySaves() {
        seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        StepCreateDraft draft = StepCreateDraft.start(occurrence, false);
        draft = draft.change(draft.step.withText("Ungespeichert").withIntervalDays(null)
                .withAmount(StepAmount.duration(0))).status("Alter Fehler", true);
        List<String> before = snapshot("task_steps", "occurrence_steps", "task_write_receipts");
        ManualExecutor worker = new ManualExecutor();
        mount(savedCreate(draft), worker);
        StepCreateDraft restored = createDraft();
        assertEquals(draft.requestId, restored.requestId);
        assertEquals(draft.step, restored.step);
        assertFalse(restored.saving);
        assertTrue(restored.reconciling);
        assertFalse(restored.editable());
        changeStep(restored, EditorStepChange.title("Zu früh"));
        model.saveStepDialog();
        assertEquals(draft.step, createDraft().step);
        worker.runAll(); idle();
        assertTrue(createDraft().editable());
        assertTrue(createDraft().validated);
        assertEquals("Alter Fehler", createDraft().error);
        assertEquals(draft.step, createDraft().step);
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));
        model.cancelStepDialog();
        assertNull(model.state().getValue().stepDialog);
    }

    @Test public void restoredCommittedCreationIsDismissedWithoutAllowingChangesOrRecreatingDeletedData() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        StepCreateDraft draft = StepCreateDraft.start(occurrence, false);
        draft = draft.change(draft.step.withText("Schon gespeichert"));
        assertTrue(cases.today.addTodayStep.executeOnce(draft.requestId, occurrence, draft.step.definition(0, false)));
        String added = repository.steps.occurrenceSteps(occurrence).get(1).id;
        assertEquals(RemoveTodayStep.Result.REMOVED, cases.today.removeTodayStep.execute(added));
        List<String> before = snapshot("task_steps", "occurrence_steps", "task_write_receipts");

        ManualExecutor worker = new ManualExecutor();
        mount(savedCreate(draft), worker);
        changeStep(createDraft(), EditorStepChange.title("Darf nicht verworfen oder erneut erstellt werden"));
        model.saveStepDialog();
        assertEquals("Schon gespeichert", createDraft().step.text);
        worker.runAll(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(1, repository.stepTemplates.templates(task).size());
        assertNull(repository.steps.findOccurrenceStep(added));
        assertEquals(before, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));
    }

    @Test public void committedCreationWithoutItsAcknowledgmentIsConsumedOnRestoreWithoutAnotherWrite() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        SavedStateHandle handle = new SavedStateHandle();
        ManualExecutor worker = new ManualExecutor();
        mount(handle, worker);
        worker.runAll(); idle();
        model.dispatch(new TodayAction.CreateStep(occurrence));
        worker.runAll(); idle();
        changeStep(createDraft(), EditorStepChange.title("Einmal anlegen"));
        model.saveStepDialog();
        StepCreateDraft saving = createDraft();
        assertTrue(saving.saving);
        model.saveStepDialog();
        assertEquals(1, worker.pending.size());
        worker.runAll(); // Commit finished, but its main-thread acknowledgment has not run.
        model.onCleared();
        idle();
        assertSame(saving, createDraft());
        assertEquals(2, repository.stepTemplates.templates(task).size());
        assertTrue(cases.today.addTodayStep.wasApplied(saving.requestId));
        List<String> committed = snapshot("task_steps", "occurrence_steps", "task_write_receipts");

        invalidations.close();
        worker = new ManualExecutor();
        mount(handle, worker);
        assertFalse(createDraft().saving);
        assertFalse(createDraft().editable());
        worker.runAll(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertFalse(handle.contains("today.stepDialog"));
        assertEquals(committed, snapshot("task_steps", "occurrence_steps", "task_write_receipts"));
    }

    @Test public void oldQueuedCreationCannotCommitAfterTheRestoredOwnerAcceptsNewInput() {
        TaskId task = seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        SavedStateHandle handle = new SavedStateHandle();
        ManualExecutor oldWorker = new ManualExecutor();
        mount(handle, oldWorker);
        oldWorker.runAll(); idle();
        model.dispatch(new TodayAction.CreateStep(occurrence));
        oldWorker.runAll(); idle();
        changeStep(createDraft(), EditorStepChange.title("Alte Eingabe"));
        model.saveStepDialog();
        String requestId = createDraft().requestId;
        assertEquals(1, oldWorker.pending.size());
        model.onCleared();
        invalidations.close();

        ManualExecutor newWorker = new ManualExecutor();
        mount(handle, newWorker);
        newWorker.runAll(); idle(); // The new receipt check runs before the old queued write.
        assertTrue(createDraft().editable());
        assertEquals(requestId, createDraft().requestId);
        changeStep(createDraft(), EditorStepChange.title("Neue Eingabe nach Wiederherstellung"));
        oldWorker.runAll(); idle();
        assertEquals("Neue Eingabe nach Wiederherstellung", createDraft().step.text);
        assertFalse(cases.today.addTodayStep.wasApplied(requestId));
        assertEquals(1, repository.stepTemplates.templates(task).size());

        model.saveStepDialog();
        newWorker.runAll(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(2, repository.stepTemplates.templates(task).size());
        assertEquals(2, repository.steps.occurrenceSteps(occurrence).size());
        assertEquals("Neue Eingabe nach Wiederherstellung", repository.stepTemplates.templates(task).get(1).text);
        assertEquals("Neue Eingabe nach Wiederherstellung",
                repository.steps.occurrenceSteps(occurrence).get(1).text);
        assertTrue(cases.today.addTodayStep.wasApplied(requestId));
    }

    @Test public void failedReceiptReadKeepsCreationLockedAndRetryOnlyRestoresTheDraft() {
        seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        StepCreateDraft draft = StepCreateDraft.start(occurrence, false);
        draft = draft.change(draft.step.withText("Entwurf"));
        db.catalog().insertReceipt(new TaskWriteReceiptEntity("TODAY_STEP_ADD", draft.requestId, "not-json"));
        mount(savedCreate(draft)); idle();
        assertTrue(createDraft().receiptCheckRequired);
        assertFalse(createDraft().reconciling);
        assertFalse(createDraft().busy());
        assertFalse(createDraft().editable());
        assertFalse(createDraft().error.isEmpty());
        changeStep(createDraft(), EditorStepChange.title("Nicht zulassen"));
        assertEquals("Entwurf", createDraft().step.text);
        db.getOpenHelper().getWritableDatabase().execSQL(
                "DELETE FROM task_write_receipts WHERE scope=? AND requestId=?",
                new Object[]{"TODAY_STEP_ADD", draft.requestId});

        model.saveStepDialog(); idle();
        assertTrue(createDraft().editable());
        assertEquals("Entwurf", createDraft().step.text);
        assertEquals("", createDraft().error);
        assertFalse(cases.today.addTodayStep.wasApplied(draft.requestId));
        assertEquals(1, repository.steps.occurrenceSteps(occurrence).size());
        model.saveStepDialog(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertEquals(2, repository.steps.occurrenceSteps(occurrence).size());
    }

    @Test public void pendingCreationAndReceiptResultsCannotReopenCanceledOrHiddenDialogs() {
        seed();
        String occurrence = repository.steps.findOccurrenceStep(execution).occurrenceId;
        ManualExecutor worker = new ManualExecutor();
        mount(new SavedStateHandle(), worker);
        worker.runAll(); idle();
        model.dispatch(new TodayAction.CreateStep(occurrence));
        model.dispatch(new TodayAction.EditStep(execution));
        worker.runAll();
        model.setStepDialogsAvailable(false);
        model.setStepDialogsAvailable(true);
        idle();
        assertNull(model.state().getValue().stepDialog);
        assertNull(model.state().getValue().firstRequest());

        model.dispatch(new TodayAction.CreateStep(occurrence));
        worker.runAll(); idle();
        StepCreateDraft opened = createDraft();
        assertNotNull(opened);
        model.dispatch(new TodayAction.EditStep(execution));
        assertSame(opened, createDraft());
        changeStep(opened, EditorStepChange.title("Bleibt bei Navigation"));
        model.setStepDialogsAvailable(false);
        model.setStepDialogsAvailable(true);
        assertEquals("Bleibt bei Navigation", createDraft().step.text);

        StepCreateDraft restoring = createDraft();
        model.onCleared(); invalidations.close();
        worker = new ManualExecutor();
        mount(savedCreate(restoring), worker);
        model.cancelStepDialog();
        worker.runAll(); idle();
        assertNull(model.state().getValue().stepDialog);
        assertNull(model.state().getValue().firstRequest());
    }

    private void changeStep(StepDialogDraft rendered, EditorStepChange... changes) {
        String stepId = rendered instanceof StepEditDraft
                ? ((StepEditDraft) rendered).step.id : ((StepCreateDraft) rendered).step.id;
        for (EditorStepChange change : changes) model.changeStepEdit(rendered.id, stepId, change);
    }

    private StepCreateDraft createDraft() {
        return model.state().getValue().stepDialog instanceof StepCreateDraft
                ? (StepCreateDraft) model.state().getValue().stepDialog : null;
    }

    private SavedStateHandle savedCreate(StepCreateDraft draft) {
        Bundle value = new Bundle();
        value.putBundle("create", draft.saved());
        return new SavedStateHandle(Map.of("today.stepDialog", value));
    }

    private StepEditDraft stepDraft() {
        return model.state().getValue().stepDialog instanceof StepEditDraft
                ? (StepEditDraft) model.state().getValue().stepDialog : null;
    }

    private StepNoteDraft noteDraft() {
        return model.state().getValue().stepDialog instanceof StepNoteDraft
                ? (StepNoteDraft) model.state().getValue().stepDialog : null;
    }

    private void mount(SavedStateHandle handle) {
        mount(handle, new DirectExecutor());
    }

    private void mount(SavedStateHandle handle, ExecutorService worker) {
        Context context = ApplicationProvider.getApplicationContext();
        AppLogger logger = new AppLogger() {
            public void info(String tag, String message) { }
            public void error(String tag, String message, Throwable error) { }
        };
        CalendarDataSource calendar = new CalendarDataSource() {
            public CalendarResult loadToday() { return new CalendarResult.Success(List.of()); }
            public Subscription observeChanges(Runnable observer) { return () -> { }; }
        };
        UiPreferences preferences = new UiPreferences(context, logger);
        invalidations = new PresentationInvalidationSource(new DatabaseInvalidationSource(db),
                new CalendarInvalidationSource(calendar), new PreferenceInvalidationSource(preferences),
                TestClockSignals.utc(clock, observer -> () -> { }), Runnable::run);
        AndroidUiTextProvider texts = new AndroidUiTextProvider(context);
        DashboardPresenter presenter = new DashboardPresenter(cases.today.loadDashboard,
                DashboardTexts.projection(texts), cases.currentDay(() -> { }));
        model = new TodayViewModel(cases.today, cases.catalog, presenter, calendar, preferences, clock,
                logger, texts, invalidations, handle, worker, Runnable::run);
    }
    private void idle() { ShadowLooper.idleMainLooper(); }
    private static class DirectExecutor extends AbstractExecutorService {
        private boolean stopped;
        public void shutdown() { stopped = true; }
        public List<Runnable> shutdownNow() { stopped = true; return List.of(); }
        public boolean isShutdown() { return stopped; }
        public boolean isTerminated() { return stopped; }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return stopped; }
        public void execute(Runnable task) { task.run(); }
    }

    private static final class ManualExecutor extends DirectExecutor {
        private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
        @Override public void execute(Runnable task) { pending.add(task); }
        void runAll() {
            int remaining = 100;
            while (!pending.isEmpty() && remaining-- > 0) pending.remove().run();
            assertTrue("Worker did not become idle", pending.isEmpty());
        }
    }

    private TaskId seed() {
        TaskStepDefinition step = new TaskStepDefinition(null, 0, "Rudern", 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(3, 12)), "40 kg", StepActivationKind.SCHEDULED);
        TaskId task = cases.catalog.definitions.create(new TaskDefinition("Training", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(step)));
        source = db.stepTemplates().templates(task.value).get(0).id;
        cases.today.materializeDue.execute();
        execution = value("SELECT id FROM occurrence_steps WHERE sourceTemplateId='" + source + "'");
        assertNotNull(execution); return task;
    }
    private TaskId seedFlow() {
        List<TaskStepDefinition> steps = List.of(
                new TaskStepDefinition(null, 0, "Start", 0, 0, StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED),
                new TaskStepDefinition(null, 1, "Folge", 0, 0, StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.FOLLOW_UP));
        TaskId task = cases.flows.saveGraph.execute(new FlowGraphEdit(null, "Ablauf",
                new FlowTileGraph(List.of("a", "b"), List.of(new FlowTileGraph.Link("a", "b"))),
                steps, new LinkedHashMap<>(Map.of("a", FlowDelayPolicy.fixed(0), "b", FlowDelayPolicy.fixed(0))), List.of(), List.of()));
        source = db.stepTemplates().templates(task.value).get(0).id;
        return task;
    }
    private TaskStepDefinition definition(TaskStepDefinition old, String text, StepAmount amount,
                                           RestTimerPolicy rest, String note, int weekdays, int interval) {
        return new TaskStepDefinition(old.id, old.position, text, weekdays, interval,
                new StepPrescription(amount, rest), note, old.activationKind);
    }
    private int count(String table) { return Integer.parseInt(value("SELECT COUNT(*) FROM " + table)); }
    private String value(String sql) {
        try (Cursor cursor = db.getOpenHelper().getReadableDatabase().query(sql)) {
            return cursor.moveToFirst() && !cursor.isNull(0) ? cursor.getString(0) : null;
        }
    }
    private List<String> runtimeState() {
        List<String> rows = snapshot("step_flow_runs", "flow_run_resources", "flow_run_edges");
        try (Cursor cursor = db.getOpenHelper().getReadableDatabase().query(
                "SELECT id,state,readyAtEpochMillis,actionAtEpochMillis,earnedTau,chosenDelayMillis FROM flow_run_steps ORDER BY id")) {
            while (cursor.moveToNext()) for (int i = 0; i < cursor.getColumnCount(); i++) rows.add(cursor.getString(i));
        }
        return rows;
    }
    private List<String> snapshot(String... tables) {
        List<String> rows = new ArrayList<>();
        for (String table : tables) try (Cursor cursor = db.getOpenHelper().getReadableDatabase().query("SELECT * FROM " + table + " ORDER BY rowid")) {
            rows.add(table);
            while (cursor.moveToNext()) for (int i = 0; i < cursor.getColumnCount(); i++) rows.add(cursor.getString(i));
        }
        return rows;
    }
}
