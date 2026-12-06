package de.thonktank.autosecretary

import android.app.DatePickerDialog
import android.content.DialogInterface
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate

/** Exercises the real host binding retained by Android's date-picker callback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-xhdpi")
class TaskEditorHostActionsRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun pickerAppliesWithinItsSessionAndCannotChangeALaterNewTask() {
        val visibleProperty = "robolectric.areWindowsMarkedVisible"
        val previousVisibility = System.getProperty(visibleProperty)
        System.setProperty(visibleProperty, "true")
        var picker: DatePickerDialog? = null
        try {
            Robolectric.buildActivity(TaskEditorComposeHarnessActivity::class.java).use { host ->
                try {
                    compose.runOnUiThread {
                        host.setup()
                        host.get().render(newTask("Erste Aufgabe"))
                    }
                    compose.onNodeWithText("Datum…").performScrollTo().performClick()
                    picker = showingPicker()
                    val firstDate = host.get().today.plusDays(7)
                    confirmDate(picker, firstDate)
                    compose.runOnIdle {
                        assertEquals(firstDate, host.get().state.draft.deadlineOn)
                    }

                    compose.onNodeWithText("Datum…").performScrollTo().performClick()
                    picker = showingPicker()
                    val nextTask = newTask("Zweite Aufgabe")
                    compose.runOnIdle {
                        assertNull(host.get().state.taskId)
                        assertNull(nextTask.taskId)
                        host.get().render(nextTask)
                    }
                    // This is the actual callback installed before the new session was bound.
                    confirmDate(picker, firstDate.plusDays(3))
                    compose.runOnIdle {
                        assertSame(nextTask, host.get().state)
                        assertNull(host.get().state.draft.deadlineOn)
                        assertEquals(0, host.get().saveCount)
                    }
                } finally {
                    compose.runOnUiThread { picker?.takeIf { it.isShowing }?.dismiss() }
                }
            }
        } finally {
            if (previousVisibility == null) System.clearProperty(visibleProperty)
            else System.setProperty(visibleProperty, previousVisibility)
            assertEquals(previousVisibility, System.getProperty(visibleProperty))
        }
    }

    private fun newTask(title: String): EditorUiState = TaskEditorStateReducer.updateTitle(
        TaskEditorStateReducer.updateRecurrence(EditorUiState.create(), Recurrence.ONCE), title,
    )

    private fun showingPicker(): DatePickerDialog {
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("Expected the native date picker", dialog is DatePickerDialog && dialog.isShowing)
        return dialog as DatePickerDialog
    }

    private fun confirmDate(picker: DatePickerDialog?, date: LocalDate) {
        compose.runOnIdle {
            val dialog = checkNotNull(picker)
            dialog.updateDate(date.year, date.monthValue - 1, date.dayOfMonth)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        }
        compose.waitForIdle()
    }
}
