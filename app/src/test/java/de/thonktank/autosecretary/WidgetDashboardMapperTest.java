package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.widget.WidgetDashboardMapper;
import de.thonktank.autosecretary.widget.WidgetDashboardUiModel;
import de.thonktank.autosecretary.testing.StepTestFixtures;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WidgetDashboardMapperTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 20);

    @Test public void mapsDomainStraightIntoWidgetOwnedContent() {
        Context context = ApplicationProvider.getApplicationContext();
        WidgetDashboardUiModel result = mapSteps(context);

        assertNotNull(result.focus);
        assertEquals("Gym", result.focus.title);
        assertEquals("Kniebeugen", result.focus.steps.get(0).title);
        assertEquals("3 × 8 Wdh. · 60 kg", result.focus.steps.get(0).subtitle);
        assertFalse(result.focus.steps.get(0).done);
        assertTrue(result.focus.steps.get(0).requiresApp);
        assertTrue(result.focus.steps.get(1).done);
        assertTrue(result.focus.steps.get(1).requiresApp);
        assertFalse(result.focus.steps.get(2).done);
        assertFalse(result.focus.steps.get(2).requiresApp);
        assertTrue(result.focus.steps.get(3).done);
        assertFalse(result.focus.steps.get(3).requiresApp);
        assertFalse(result.focus.requiresApp);
        assertEquals("Rechnung bezahlen", result.afterTitle);
    }

    static WidgetDashboardUiModel mapSteps(Context context) {
        Task gym = task("gym", "Gym", 1);
        Occurrence occurrence = occurrence(gym, "gym-today");
        OccurrenceStep step = StepTestFixtures.occurrence("squats", occurrence.id, 0,
                "Kniebeugen", false, StepAmount.setsReps(3, 8), "60 kg",
                Collections.singletonList(8));
        OccurrenceStep finished = StepTestFixtures.occurrence("rows", occurrence.id, 1,
                "Rudern", true, StepAmount.setsReps(2, 8), "", Arrays.asList(8, 8));
        OccurrenceStep binary = StepTestFixtures.occurrence("water", occurrence.id, 2,
                "Wasser holen", false);
        OccurrenceStep binaryDone = StepTestFixtures.occurrence("shoes", occurrence.id, 3,
                "Schuhe anziehen", true);
        Task invoice = task("invoice", "Rechnung bezahlen", 2);
        Dashboard dashboard = new Dashboard(0, Arrays.asList(
                new DashboardTask(gym, occurrence, Arrays.asList(step, finished, binary, binaryDone), false),
                new DashboardTask(invoice, occurrence(invoice, "invoice-today"),
                        Collections.emptyList(), false)));

        return new WidgetDashboardMapper(new AndroidUiTextProvider(context)).map(dashboard, TODAY);
    }

    private static Task task(String id, String title, long order) {
        return Task.restore(TaskId.of(id), title, Recurrence.DAILY, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, order, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
    }

    private static Occurrence occurrence(Task task, String id) {
        return new Occurrence(id, task.id, TODAY, TaskSlot.MORNING, OccurrenceState.OPEN,
                0, null);
    }
}
