package de.thonktank.autosecretary.presentation.today;

import android.os.Bundle;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TodayRequestSavedStateAdapterTest {
    @Test public void obsoleteMoveDialogIsSkippedWithoutLosingTheNextMenu() {
        var adapter = new TodayRequestSavedStateAdapter();
        var target = TaskActionTarget.of("task", TodayItemTarget.occurrence("occ"), "Titel",
                TaskSlot.MORNING, false, false);
        Bundle saved = adapter.encode(List.of(
                TodayRequest.task("old", TodayRequest.Kind.TASK_MENU, target),
                TodayRequest.task("next", TodayRequest.Kind.TASK_MENU, target)));
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        items.get(0).putString("kind", "CHOOSE_MOVE");
        List<TodayRequest> restored = adapter.decode(saved);
        assertEquals(1, restored.size());
        assertEquals("next", restored.get(0).id);
        assertEquals(TodayRequest.Kind.TASK_MENU, restored.get(0).kind);
    }

    @Test public void invalidDayDropsOnlyItsOwnRequest() {
        var adapter = new TodayRequestSavedStateAdapter();
        var target = TaskActionTarget.of("task", TodayItemTarget.occurrence("occ"), "Titel",
                TaskSlot.MORNING, false, false);
        LocalDate day = LocalDate.of(2026, 11, 28);
        Bundle saved = adapter.encode(List.of(TodayRequest.endDay("first", target, day),
                TodayRequest.endDay("bad", target, day), TodayRequest.endDay("last", target, day)));
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        items.get(1).putString("requested_day", "2026-02-31");
        List<TodayRequest> restored = adapter.decode(saved);
        assertEquals(List.of("first", "last"), restored.stream().map(value -> value.id).toList());
        assertEquals(day, restored.get(1).requestedDay);
    }

    @Test public void equalIdsRetainTheirPlacementKindAndLegacyRequestsDefaultToOccurrences() {
        var adapter = new TodayRequestSavedStateAdapter();
        List<TodayRequest> requests = new ArrayList<>();
        for (var item : List.of(TodayItemTarget.task("id"), TodayItemTarget.flowTaskSheet("id"),
                TodayItemTarget.occurrence("id"), TodayItemTarget.occurrence("bad"))) {
            var target = TaskActionTarget.of("task", item, "Titel", TaskSlot.MORNING, false, false);
            requests.add(TodayRequest.task(item.key(), TodayRequest.Kind.TASK_MENU, target));
        }
        Bundle saved = adapter.encode(requests);
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        items.get(2).remove("target_kind");
        items.get(3).putString("target_kind", "unknown");
        assertEquals(List.of("TASK:id", "FLOW_TASK_SHEET:id", "OCCURRENCE:id"),
                adapter.decode(saved).stream().map(request -> request.target.item.key()).toList());
    }
}
