package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskSlot
import java.io.IOException
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TaskEditorSessionStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun unfinishedBatchSurvivesProcessRestorationBeforeBeingSplit() {
        val store = TaskEditorSessionStore(folder.root, UUID.randomUUID().toString())
        val today = java.time.LocalDate.of(2026, 8, 17)
        val draft = EditorUiState.create().draft.copy(title = "Morgenroutine")
        val reducer = de.thonktank.autosecretary.editor.TaskEditorStateReducer
        val adding = reducer.reduce(EditorUiState.review("task", draft, draft),
            TaskEditorAction.beginBatch(), today).state
        val raw = reducer.reduce(adding, TaskEditorAction.changeStep(adding.navigation.expandedStepId,
            de.thonktank.autosecretary.editor.EditorStepChange.title("Lüften\nBett machen")), today).state
        store.schedule(raw)
        store.close()
        val restored = TaskEditorSessionStore(folder.root, store.id)
        val editor = EditorUiState.fromBundle(restored.restore())
        assertTrue(editor.navigation.addingSteps)
        val result = reducer.reduce(editor, TaskEditorAction.save(), today)
        assertEquals(listOf("Lüften", "Bett machen"), result.state.draft.steps.map { it.text })
        restored.discard()
    }

    @Test fun previousOwnerCannotWriteOrDiscardAfterRecovery() {
        val id = UUID.randomUUID().toString()
        val previous = TaskEditorSessionStore(folder.root, id)
        previous.schedule(draft("Erster Entwurf"))
        previous.checkpoint()
        val recovered = TaskEditorSessionStore(folder.root, id)
        assertEquals("Erster Entwurf", EditorUiState.fromBundle(recovered.restore()).draft.title)
        previous.schedule(draft("Überholt"))
        assertThrows(IOException::class.java) { previous.checkpoint() }
        assertThrows(IOException::class.java) { previous.discard() }
        recovered.schedule(draft("Aktuell"))
        recovered.close()
        val nextOwner = TaskEditorSessionStore(folder.root, id)
        assertEquals("Aktuell", EditorUiState.fromBundle(nextOwner.restore()).draft.title)
        nextOwner.discard()
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    private fun draft(title: String) = TaskEditorTestFixtures.withLabels(EditorUiState.create(), title, TaskSlot.MORNING,
        Recurrence.DAILY, 2, 0, listOf("Schritt"))
}
