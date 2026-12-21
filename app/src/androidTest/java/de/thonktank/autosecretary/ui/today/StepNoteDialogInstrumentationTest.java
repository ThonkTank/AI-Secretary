package de.thonktank.autosecretary.ui.today;

import static org.junit.Assert.*;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.content.Context;
import android.database.Cursor;
import android.view.accessibility.AccessibilityWindowInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Condition;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.AutoSecretaryApplication;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;

/** Full and note-only modes of the shared step editor, using real product windows and Room. */
@RunWith(AndroidJUnit4.class)
public final class StepNoteDialogInstrumentationTest {
    private static final long TIMEOUT = 10_000;
    private static final String ORIGINAL = "40 kg";
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final List<TaskId> created = new ArrayList<>();
    private Context context;
    private AppContainer container;
    private UiDevice device;
    private ProductActivitySession session;
    private String keyboardSetting, keyboardPackage;
    private int accessibilityFlags;
    private String stepTitle, templateId, occurrenceStepId, noteTargetId;

    @Before public void setUp() throws Exception {
        context = instrumentation.getTargetContext();
        assertEquals("Fixtures must not touch a production installation",
                "de.thonktank.autosecretary.test", context.getPackageName());
        container = AutoSecretaryApplication.from(context).container();
        device = UiDevice.getInstance(instrumentation);
        keyboardPackage = device.executeShellCommand("settings get secure default_input_method").trim().split("/")[0];
        keyboardSetting = device.executeShellCommand("settings get secure show_ime_with_hard_keyboard").trim();
        device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1");
        AccessibilityServiceInfo info = instrumentation.getUiAutomation().getServiceInfo();
        accessibilityFlags = info.flags;
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        instrumentation.getUiAutomation().setServiceInfo(info);
    }

    @After public void tearDown() throws Exception {
        try {
            if (session != null) session.close();
        } finally {
            try {
                for (TaskId id : created) container.catalog.definitions.delete(id);
            } finally {
                if (keyboardSetting != null) device.executeShellCommand("null".equals(keyboardSetting)
                        ? "settings delete secure show_ime_with_hard_keyboard"
                        : "settings put secure show_ime_with_hard_keyboard " + keyboardSetting);
                AccessibilityServiceInfo info = instrumentation.getUiAutomation().getServiceInfo();
                info.flags = accessibilityFlags;
                instrumentation.getUiAutomation().setServiceInfo(info);
            }
        }
    }

    @Test public void menuSavePersistsMultilineNoteAndKeepsRepetitionProgress() {
        seed(false);
        openNote();
        enter("42 kg\nSitz 7");
        save();
        assertStored("42 kg\nSitz 7");
        session.recreate();
        openNote();
        assertEquals("42 kg\nSitz 7", input().getText());
        cancel();
    }

    @Test public void cancelLeavesExecutionAndTemplateUnchanged() {
        seed(false);
        openNote();
        enter("Nicht speichern");
        cancel();
        assertStored(ORIGINAL);
        openNote();
        assertEquals(ORIGINAL, input().getText());
        cancel();
    }

    @Test public void emptyTextClearsExecutionAndTemplate() {
        seed(false);
        openNote();
        enter("");
        save();
        assertStored("");
        openNote();
        assertEditorText("");
        cancel();
    }

    @Test public void activityRecreationRetainsUnsavedDraftAndSaveButtonWorks() {
        seed(false);
        openNote();
        enter("45 kg\nLangsam");
        session.recreate();
        assertEquals("45 kg\nLangsam", input().getText());
        assertStored(ORIGINAL);
        assertKeyboardVisible();
        save();
        assertStored("45 kg\nLangsam");
    }

    @Test public void flowCandidateMenuEditsTemplateWithoutStartingRun() {
        TaskId task = seed(true);
        openNote();
        enter("50 kg\nStartnotiz");
        save();
        assertStored("50 kg\nStartnotiz");
        session.recreate();
        openNote();
        assertEquals("50 kg\nStartnotiz", input().getText());
        cancel();
        try (Cursor rows = container.database.getOpenHelper().getReadableDatabase().query(
                "SELECT COUNT(*) FROM step_flow_runs WHERE taskId=?", new Object[]{task.value})) {
            assertTrue(rows.moveToFirst());
            assertEquals("Editing a candidate must not start its flow", 0, rows.getInt(0));
        }
        assertEquals(0, occurrenceIds().size());
    }

    @Test public void orphanExecutionMenuStillEditsItsNoteWithoutRecreatingTemplate() {
        seed(false);
        removeTemplate();

        openNote();
        assertEquals(ORIGINAL, input().getText());
        assertFalse("Note-only mode must not invent editable source fields",
                device.hasObject(By.text(context.getString(R.string.step_amount_label))));
        enter("45 kg\nOhne Vorlage");
        save();

        assertNull("Editing an orphan must not recreate its deleted template",
                container.database.stepTemplates().template(templateId));
        assertExecutionStored("45 kg\nOhne Vorlage");
        session.recreate();
        openNote();
        assertEquals("45 kg\nOhne Vorlage", input().getText());
        enter("Nicht speichern");
        cancel();
        assertExecutionStored("45 kg\nOhne Vorlage");
    }

    @Test public void noteOnlyRecreationRetainsDraftAndKeyboardUntilExplicitSave() {
        seed(false);
        removeTemplate();
        openNote();
        enter("47 kg\nNach Neustart speichern");
        session.recreate();

        assertEquals("47 kg\nNach Neustart speichern", input().getText());
        assertKeyboardVisible();
        assertExecutionStored(ORIGINAL);
        assertNull(container.database.stepTemplates().template(templateId));
        save();
        assertExecutionStored("47 kg\nNach Neustart speichern");
        assertNull(container.database.stepTemplates().template(templateId));
    }

    private void removeTemplate() {
        container.database.stepTemplates().deleteTemplate(templateId);
        noteTargetId = occurrenceStepId;
        session.recreate();
    }

    private TaskId seed(boolean flow) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        stepTitle = "Rudern " + suffix;
        TaskStepDefinition step = new TaskStepDefinition(null, 0, stepTitle, 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(3, 12)), ORIGINAL, StepActivationKind.SCHEDULED);
        TaskId task = flow ? container.flows.saveGraph.execute(new FlowGraphEdit(null,
                "Notizablauf " + suffix, new FlowTileGraph(List.of("start"), List.of()),
                List.of(step), Map.of("start", FlowDelayPolicy.fixed(0)), List.of(), List.of()))
                : container.catalog.definitions.create(new TaskDefinition("Notiztest " + suffix, null,
                TaskSlot.MORNING, Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(step)));
        created.add(task);
        templateId = container.database.stepTemplates().templates(task.value).get(0).id;
        noteTargetId = templateId;
        container.today.materializeDue.execute();
        if (!flow) {
            List<String> ids = occurrenceIds();
            assertEquals(1, ids.size());
            occurrenceStepId = ids.get(0);
            container.today.steps.recordSetResult(occurrenceStepId, new SetResult(10));
        }
        TodayQueue.Entry entry = TodayQueue.visible(container.today.loadDashboard.execute(container.clock.today()),
                container.clock.today()).stream().filter(e -> e.task != null ? e.task.task.id.equals(task) : e.sheet.task.id.equals(task))
                .findFirst().orElseThrow(AssertionError::new);
        assertTrue(container.today.moveItem.execute(entry.kind, entry.id, MoveTodayItem.Action.FIRST));
        session = new ProductActivitySession(instrumentation);
        session.launch();
        String title = entry.task == null ? entry.sheet.task.title : entry.task.task.title;
        object(By.descStartsWith(context.getString(R.string.today_open_task, title))).click();
        return task;
    }

    private List<String> occurrenceIds() {
        List<String> ids = new ArrayList<>();
        try (Cursor rows = container.database.getOpenHelper().getReadableDatabase().query(
                "SELECT id FROM occurrence_steps WHERE sourceTemplateId=?", new Object[]{templateId})) {
            while (rows.moveToNext()) ids.add(rows.getString(0));
        }
        return ids;
    }

    private void openNote() {
        openStepMenu();
        object(By.res("step-editor:dialog"));
        assertKeyboardVisible();
        input().click();
        assertKeyboardVisible();
    }
    private void openStepMenu() {
        object(By.desc(context.getString(R.string.content_step_actions, stepTitle))).click();
        object(By.text(context.getString(R.string.action_edit_step))).click();
    }
    private UiObject2 input() {
        BySelector selector = By.res("step:" + noteTargetId + ":note");
        UiObject2 found = device.findObject(selector);
        for (int scroll = 0; found == null && scroll < 6; scroll++) {
            // Compose scrolling does not always emit TYPE_VIEW_SCROLLED; wait for
            // the actual note field instead of relying on scroll()'s event result.
            object(By.res("step-editor:fields")).scroll(Direction.DOWN, .7f);
            device.waitForIdle();
            found = device.findObject(selector);
        }
        return object(selector);
    }
    private UiObject2 object(BySelector selector) {
        UiObject2 result = device.wait(Until.findObject(selector), TIMEOUT);
        assertNotNull("Missing product control: " + selector, result);
        return result;
    }
    private void enter(String text) {
        input().setText(text);
        assertEditorText(text);
    }
    private void assertEditorText(String expected) {
        // Compose exposes the editable value separately from its visual placeholder.
        assertEquals(expected, Objects.toString(input().getText(), ""));
    }
    private void save() {
        assertKeyboardVisible();
        object(By.res("step-editor:save")).click();
        assertTrue("Save must close the dialog", device.wait(
                Until.gone(By.res("step-editor:dialog")), TIMEOUT));
    }
    private void cancel() {
        object(By.res("step-editor:cancel")).click();
        assertTrue("Cancel must close the dialog", device.wait(
                Until.gone(By.res("step-editor:dialog")), TIMEOUT));
    }
    private void assertKeyboardVisible() {
        // The keyboard node can appear before its IME window during an animation.
        Condition<UiDevice, Boolean> keyboardVisible = current ->
                current.hasObject(By.pkg(keyboardPackage))
                        && instrumentation.getUiAutomation().getWindows().stream()
                        .anyMatch(window -> window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD);
        assertTrue("Soft keyboard and an input-method window must be visible while editing",
                device.wait(keyboardVisible, TIMEOUT));
    }

    private void assertStored(String expected) {
        assertEquals(expected, container.database.stepTemplates().template(templateId).note);
        assertExecutionStored(expected);
    }

    private void assertExecutionStored(String expected) {
        if (occurrenceStepId == null) return;
        assertEquals(expected, container.database.steps().occurrenceStep(occurrenceStepId).note);
        assertFalse(container.database.steps().occurrenceStep(occurrenceStepId).done);
        var results = container.database.steps().repetitionResults(occurrenceStepId);
        assertEquals(1, results.size());
        assertEquals(10, results.get(0).actualRepetitions);
    }
}
