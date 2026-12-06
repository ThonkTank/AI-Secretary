package de.thonktank.autosecretary

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import de.thonktank.autosecretary.editor.EditorStepChange
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TaskEditorHostRestorationTest {
    @Test fun largeWizardRestoresRawInputAndNavigationThroughASmallActivityParcel() {
        val firstHost = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val previous = editor(firstHost.get())
        previous.dispatch(TaskEditorAction.openNew())
        val steps = List(480) { index -> "Schritt $index — " + "Ü".repeat(1400) }
        val generation = previous.state().value.inputGeneration
        fun input(action: TaskEditorAction) = previous.dispatch(TaskEditorAction.input(generation, action))
        input(TaskEditorAction.title("Titel   "))
        steps.forEach { label ->
            input(TaskEditorAction.addStep())
            val id = checkNotNull(previous.state().value.content.navigation.expandedStepId)
            input(TaskEditorAction.changeStep(id, EditorStepChange.title(label)))
        }
        input(TaskEditorAction.navigate(EditorUiState.Page.STEPS, true))
        input(TaskEditorAction.expandStep(previous.state().value.content.draft.steps[7].id))
        val draft = previous.state().value.content
        val saved = Bundle()
        try {
            firstHost.pause().saveInstanceState(saved).stop()
        } finally {
            firstHost.destroy()
        }
        val parcel = Parcel.obtain()
        val restored = try {
            parcel.writeBundle(draft.toBundle())
            assertTrue("Fixture must exceed 1 MiB", parcel.dataSize() > 1024 * 1024)
            parcel.setDataSize(0)
            parcel.setDataPosition(0)
            parcel.writeBundle(saved)
            assertTrue("Host saved ${parcel.dataSize()} bytes", parcel.dataSize() < 16 * 1024)
            parcel.setDataPosition(0)
            requireNotNull(parcel.readBundle(ComponentActivity::class.java.classLoader))
        } finally {
            parcel.recycle()
        }
        val secondHost = Robolectric.buildActivity(ComponentActivity::class.java).create(restored).start().resume()
        try {
            val current = editor(secondHost.get())
            val screen = runBlocking { withTimeout(10_000) { current.state().first { !it.content.loading } } }
            val content = screen.content
            assertNotSame(previous, current)
            assertNull(screen.firstRequest())
            assertEquals("Titel   ", content.draft.title)
            assertEquals(steps, content.draft.steps.map { it.text })
            assertEquals(draft.draft.steps.map { it.id }, content.draft.steps.map { it.id })
            assertEquals(draft.baseline, content.baseline)
            assertTrue(content.dirty)
            assertEquals(draft.navigation.page, content.navigation.page)
            assertEquals(draft.navigation.expandedStepId, content.navigation.expandedStepId)
            current.dispatch(TaskEditorAction.input(screen.inputGeneration, TaskEditorAction.requestClose()))
            current.dispatch(TaskEditorAction.input(screen.inputGeneration, TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DISCARD)))
        } finally {
            secondHost.pause().stop().destroy()
        }
    }

    private fun editor(host: ComponentActivity) = ViewModelProvider(host,
        TaskEditorViewModel.Factory(AutoSecretaryApplication.from(host).container()))[TaskEditorViewModel::class.java]
}
