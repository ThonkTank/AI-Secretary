package de.thonktank.autosecretary

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runEmptyComposeUiTest
import androidx.lifecycle.ViewModelProvider
import de.thonktank.autosecretary.presentation.navigation.AppDestination
import de.thonktank.autosecretary.presentation.shell.AppShellViewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskDefinition
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.domain.model.TaskKind
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.ui.today.ProductActivitySession
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.UUID

/** Real production host, worker, Room save, own edit route and cancel boundary. */
class FlowProductEditorInstrumentationTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(instrumentation)

    private var stage = "launch"
    @get:Rule val failureEvidence = object : TestWatcher() {
        override fun failed(error: Throwable, description: Description) {
            val hierarchy = runCatching {
                ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString("UTF-8")
            }.getOrElse { "Hierarchy unavailable: $it" }
            Log.e("FlowProductEditorTest", "Stage: $stage\n$hierarchy", error)
        }
    }

    @Test fun typePickerCreatesANormalTaskAndAllTasksOpensItForEditing() {
        val context = instrumentation.targetContext
        val title = "Aufgabenprüfung ${UUID.randomUUID()}"
        val renamed = "$title geändert"
        val next = By.desc(context.getString(R.string.editor_next))
        val save = By.desc(context.getString(R.string.action_save))
        try {
            ProductActivitySession(instrumentation).use { scenario ->
                scenario.launch()
                click(By.desc(context.getString(R.string.content_add_task)), "Aufgabentyp wählen")
                requireNotNull(device.wait(Until.findObject(By.text("Aufgabe")), 5_000))
                scenario.recreate()
                click(By.text("Aufgabe"), "Aufgabe nach Wiederherstellung anlegen")
                awaitText(R.string.editor_ctx_new)
                awaitText(R.string.editor_frage_titel)
                editText().text = title
                click(next, "Weiter zum Rhythmus")
                awaitText(R.string.editor_frage_rhythmus)
                click(next, "Weiter zu den Schritten")
                awaitText(R.string.editor_frage_schritte)
                click(next, "Weiter zur Zusammenfassung")
                click(save, "Normale Aufgabe anlegen")
                assertTrue(device.wait(Until.gone(By.text(context.getString(R.string.editor_ctx_new))), 5_000))
                val created = catalogTask(title)
                assertEquals(TaskKind.TASK, created.kind)

                openFromAllTasks(title)
                awaitText(R.string.editor_ctx_edit)
                val titleRow = context.getString(R.string.a11y_editor_summary_row,
                    context.getString(R.string.field_title_label), title, context.getString(R.string.editor_change))
                click(By.desc(titleRow), "Titel aus der Zusammenfassung bearbeiten")
                awaitText(R.string.editor_frage_titel)
                editText(title).text = renamed
                scenario.recreate()
                awaitText(R.string.editor_frage_titel)
                assertEquals(renamed, editText(renamed).text)
                click(next, "Geänderten Titel übernehmen")
                click(save, "Normale Aufgabe bearbeiten")
                assertTrue(device.wait(Until.gone(By.text(context.getString(R.string.editor_ctx_edit))), 5_000))
                val edited = catalogTask(renamed)
                assertEquals(created.id, edited.id)
                assertEquals(TaskKind.TASK, edited.kind)
            }
        } finally { deleteTestTasks(title, renamed) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun concurrentTaskEditsSaveTheChosenTitleAndStoredNoteThroughTheProductHost() = runEmptyComposeUiTest {
        val context = instrumentation.targetContext
        val catalog = AutoSecretaryApplication.from(context).container().catalog
        val title = "Konflikt ${UUID.randomUUID()}"
        val myTitle = "Mein Titel"
        val storedTitle = "Anderer Titel"
        val oldNote = "Alte Notiz"
        val myNote = "Eigene Notiz"
        val storedNote = "Parallel ergänzte Notiz"
        fun definition(name: String, note: String) = TaskDefinition(name, null, TaskSlot.MORNING,
            Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER, null, null, null, null, note, emptyList())
        val id = catalog.create.execute(definition(title, oldNote))
        val save = context.getString(R.string.action_save)
        try {
            ProductActivitySession(instrumentation).use { session ->
                val activity = session.launch()
                runOnUiThread {
                    ViewModelProvider(activity)[AppShellViewModel::class.java].requestEditor(AppDestination.editTask(id))
                }
                val titleRow = context.getString(R.string.a11y_editor_summary_row,
                    context.getString(R.string.field_title_label), title, context.getString(R.string.editor_change))
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription(titleRow).fetchSemanticsNodes().isNotEmpty() }
                onNodeWithContentDescription(titleRow).performScrollTo().performClick()
                onNodeWithTag("task:note").performScrollTo().performTextReplacement(myNote)
                onNodeWithTag("task:title").performScrollTo().performTextReplacement(myTitle)
                waitForIdle()
                onNodeWithText(context.getString(R.string.editor_next)).performClick()
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(save).fetchSemanticsNodes().isNotEmpty() }
                catalog.update.execute(id, definition(storedTitle, storedNote))
                onNodeWithText(save).performClick()
                val conflict = context.getString(R.string.editor_conflict_title)
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(conflict).fetchSemanticsNodes().isNotEmpty() }
                assertEquals(storedTitle, catalog.loadTaskDetails.execute(id).title)

                onNodeWithTag("task-editor:conflict:TITLE:true").performScrollTo().performClick()
                onNodeWithTag("task-editor:conflict:NOTE:false").performScrollTo().performClick()
                onNodeWithText(save).performScrollTo().performClick()
                assertTrue("Die gewählte Kombination wurde nicht in Room gespeichert",
                    device.wait(Condition<UiDevice, Boolean> {
                        val stored = catalog.loadTaskDetails.execute(id)
                        stored.title == myTitle && stored.note == storedNote
                    }, 10_000))
                waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(conflict).fetchSemanticsNodes().isEmpty() }
            }
        } finally { catalog.delete.execute(id) }
    }

    @Test fun typePickerCreatesAFlowAndAllTasksOpensTheDedicatedEditor() {
        val context = instrumentation.targetContext
        val container = AutoSecretaryApplication.from(context).container()
        val title = "Ablaufprüfung ${UUID.randomUUID()}"
        val renamed = "$title geändert"
        try {
            ProductActivitySession(instrumentation).use { scenario ->
                scenario.launch()
                scenario.recreate()
                chooseTaskType("Ablauf")
                input("title").text = title
                button("+ Schritt").click()
                input("name").text = "Vorbereiten"
                input("duration").text = "2"
                // At 320 dp the keyboard leaves only part of the form visible above its fixed actions.
                val question = "Beim Start nachfragen"
                if (!device.hasObject(By.text(question))) {
                    UiScrollable(UiSelector().resourceId("flow-editor:fields")).scrollTextIntoView(question)
                }
                button(question).click()
                button("Speichern").click()
                finishFlow()
                val created = catalogTask(title)
                assertEquals(TaskKind.FLOW, created.kind)
                openFromAllTasks(title)
                assertEquals(title, input("title").text)
                input("title").text = renamed
                finishFlow()
                assertEquals(created.id, catalogTask(renamed).id)
            }
            val saved = catalogTask(renamed).id
            val setup = container.flows.loadGraph.execute(saved)
            assertEquals(TaskKind.FLOW, setup.task.kind)
            assertEquals("Vorbereiten", setup.steps.single().text)
            val wait = setup.definition.nodes.values.single().waitAfter
            assertEquals(120_000L, wait.proposedDelayMillis())
            assertEquals(FlowDelayPolicy.Mode.REMEMBER_LAST, wait.mode)
            ActivityScenario.launch<FlowSetupActivity>(Intent(context, FlowSetupActivity::class.java)
                .putExtra(FlowSetupActivity.TASK_ID, saved.value)).use { scenario ->
                assertEquals(renamed, input("title").text)
                button("Vorbereiten").click()
                input("name").text = "Nicht speichern"
                scenario.recreate()
                assertEquals("Nicht speichern", input("name").text)
                // A modal cancel discards only that step edit. Close it before cancelling
                // the whole draft; the background action is intentionally inaccessible.
                requireNotNull(device.findObject(By.res("flow-editor:cancel-form"))).click()
                assertTrue(device.wait(Until.gone(By.res("flow-editor:form")), 5_000))
                requireNotNull(device.wait(Until.findObject(By.res("flow-editor:cancel-draft")), 5_000)).click()
                assertTrue(device.wait(Until.gone(By.res("flow-editor")), 5_000))
            }
            assertEquals("Vorbereiten", container.flows.loadGraph.execute(saved).steps.single().text)
        } finally { deleteTestTasks(title, renamed) }
    }

    private fun chooseTaskType(type: String) {
        val context = instrumentation.targetContext
        click(By.desc(context.getString(R.string.content_add_task)), "Aufgabentyp wählen")
        click(By.text(type), "$type anlegen")
    }

    private fun openFromAllTasks(title: String) {
        val context = instrumentation.targetContext
        val tab = By.res(context.resources.getResourceName(R.id.task_list_filter))
        click(tab, "Filter öffnen")
        click(By.text(context.getString(R.string.task_manage)), "Verwaltung öffnen")
        assertTrue("Die Verwaltung zeigt die Suche", device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5_000))
        editText().text = title
        click(By.desc(context.getString(R.string.a11y_edit_task, title)), "Gespeicherten Eintrag bearbeiten")
    }

    private fun awaitText(resource: Int) {
        val text = instrumentation.targetContext.getString(resource)
        stage = "Seite $text"
        assertTrue(stage, device.wait(Until.hasObject(By.text(text)), 5_000))
    }

    private fun editText(value: String? = null): UiObject2 {
        val selector = By.clazz("android.widget.EditText")
        if (value != null) selector.text(value)
        return requireNotNull(device.wait(Until.findObject(selector), 5_000)) { "Eingabefeld fehlt: $stage" }
    }

    private fun finishFlow() {
        button("Weiter").click()
        button("Fertig").click()
        assertTrue("Speichern muss den Ablaufeditor schließen", device.wait(Until.gone(By.res("flow-editor")), 10_000))
    }

    private fun catalogTask(title: String) = AutoSecretaryApplication.from(instrumentation.targetContext)
        .container().catalog.loadTaskCatalog.execute().items.single { it.task.title == title }.task

    private fun deleteTestTasks(vararg titles: String) {
        val catalog = AutoSecretaryApplication.from(instrumentation.targetContext).container().catalog
        catalog.loadTaskCatalog.execute().items.filter { it.task.title in titles }.forEach { catalog.delete.execute(it.task.id) }
    }

    private fun click(selector: BySelector, label: String) {
        stage = label
        requireNotNull(device.wait(Until.findObject(selector), 5_000)) { "Missing action $label" }
        requireNotNull(device.findObject(selector)) { "Action disappeared: $label" }.click()
    }

    private fun input(field: String): UiObject2 = requireNotNull(device.wait(
        Until.findObject(By.res("flow-editor:$field").clazz("android.widget.EditText")), 5_000))

    private fun button(label: String): UiObject2 {
        stage = "click $label"
        requireNotNull(device.wait(Until.findObject(By.desc(label).enabled(true)), 5_000)
            ?: device.findObject(By.text(label).enabled(true))) { "Missing action $label" }
        // Saving the step closes its form and keyboard. Presence alone can expose
        // the next button while Compose and the resized window still move its bounds.
        assertFalse("Layout did not settle before $label",
            requireNotNull(instrumentation.uiAutomation.rootInActiveWindow)
                .waitForStable(5_000, 300, 50, true).isTimeout)
        // Resolve fresh coordinates after the transition; never retry a dispatched click.
        return requireNotNull(device.findObject(By.desc(label).enabled(true))
            ?: device.findObject(By.text(label).enabled(true))) { "Action disappeared after layout: $label" }
    }
}
