package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.widget.WidgetDashboardMapper;
import de.thonktank.autosecretary.widget.WidgetDashboardUiModel;
import de.thonktank.autosecretary.testing.StepTestFixtures;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WidgetDashboardMapperTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 20);

    @Test public void savedOrderAndDeadlineDetermineTheWidgetFocusAndMarker() {
        var mapper = new WidgetDashboardMapper(new AndroidUiTextProvider(ApplicationProvider.getApplicationContext()));
        Task first = task("first", "Erste", 1);
        Task invoice = Task.restore(TaskId.of("invoice"), "Rechnung", Recurrence.ONCE, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, 2, false,
                null, TaskBoundKind.FOREVER, null, null, null, TODAY.plusDays(1), "");
        var old = new Occurrence("old", invoice.id, TODAY.minusDays(2), TaskSlot.EVENING,
                OccurrenceState.OPEN, 0, null);
        var earlier = new Occurrence("earlier", first.id, TODAY.minusDays(3), TaskSlot.MORNING,
                OccurrenceState.OPEN, 0, null);
        var position = new TodayPlacement(TodayPlacement.Kind.OCCURRENCE, old.id, TODAY, TaskSlot.MORNING, 0);
        Dashboard dashboard = new Dashboard(0, List.of(
                new DashboardTask(first, earlier, List.of(), false),
                new DashboardTask(invoice, old, List.of(), false)), Map.of(), List.of(), List.of(), List.of(position));
        var result = mapper.map(AgendaReference.focus(dashboard, TODAY));
        assertEquals("Rechnung", result.focus.title);
        assertEquals("Erste", result.afterTitle);
        assertFalse(result.focus.overdue);
        assertTrue(mapper.map(AgendaReference.focus(dashboard, TODAY.plusDays(2))).focus.overdue);
    }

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
        assertFalse(result.focus.steps.get(4).requiresApp);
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
        OccurrenceStep duration = StepTestFixtures.occurrence("stretch", occurrence.id, 4,
                "Dehnen", false, StepAmount.duration(30), "", Collections.emptyList());
        Task invoice = task("invoice", "Rechnung bezahlen", 2);
        Dashboard dashboard = new Dashboard(0, Arrays.asList(
                new DashboardTask(gym, occurrence, Arrays.asList(step, finished, binary, binaryDone, duration), false),
                new DashboardTask(invoice, occurrence(invoice, "invoice-today"),
                        Collections.emptyList(), false)));

        return new WidgetDashboardMapper(new AndroidUiTextProvider(context)).map(AgendaReference.focus(dashboard, TODAY));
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
