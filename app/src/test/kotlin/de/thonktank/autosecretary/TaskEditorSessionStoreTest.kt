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
