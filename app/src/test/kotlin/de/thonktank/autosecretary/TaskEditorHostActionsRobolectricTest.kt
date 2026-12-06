package de.thonktank.autosecretary

import android.app.DatePickerDialog
import android.content.DialogInterface
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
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
import org.robolectric.shadows.ShadowAlertDialog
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
                    picker = openPicker()
                    val firstDate = host.get().today.plusDays(7)
                    confirmDate(picker, firstDate)
                    compose.runOnIdle {
                        assertEquals(firstDate, host.get().state.draft.deadlineOn)
                    }

                    picker = openPicker()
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

    private fun openPicker(): DatePickerDialog {
        // Invoke the real chip handler through its accessibility action. Robolectric's
        // legacy touch injection does not open a dialog on this rendered surface.
        compose.onNodeWithText("Datum…").performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick) { click ->
                assertTrue("The date chip handles its click", click())
            }
        return showingPicker()
    }

    private fun showingPicker(): DatePickerDialog {
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog()
        val alert = ShadowAlertDialog.getLatestAlertDialog()
        assertTrue(
            "Expected the native date picker; latest=${dialog?.javaClass?.name}, " +
                "showing=${dialog?.isShowing}, latestAlert=${alert?.javaClass?.name}, " +
                "alertShowing=${alert?.isShowing}, shown=" +
                ShadowDialog.getShownDialogs().map { "${it.javaClass.name}(showing=${it.isShowing})" },
            dialog is DatePickerDialog && dialog.isShowing,
        )
        return dialog as DatePickerDialog
    }

    private fun confirmDate(picker: DatePickerDialog?, date: LocalDate) {
        compose.runOnIdle {
            val dialog = checkNotNull(picker)
            assertTrue("The native picker remains visible until confirmed", dialog.isShowing)
            dialog.updateDate(date.year, date.monthValue - 1, date.dayOfMonth)
            assertTrue("The native positive button handles confirmation",
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick())
        }
        compose.waitForIdle()
    }
}
