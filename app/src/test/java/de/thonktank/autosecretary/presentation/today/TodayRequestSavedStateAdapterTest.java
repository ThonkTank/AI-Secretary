package de.thonktank.autosecretary.presentation.today;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;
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
    @Test public void legacyIdsAndMalformedItemsDoNotHideTheLargestPendingNumber() {
        var state = new SavedStateHandle();
        var saved = new Bundle();
        ArrayList<Bundle> items = new ArrayList<>();
        for (String id : List.of("today-request-25", "today-request-old", "today-request-3")) {
            var item = new Bundle();
            item.putString("id", id);
            item.putString("kind", "REQUEST_TIMER_PERMISSIONS");
            items.add(item);
        }
        items.add(1, new Bundle());
        saved.putParcelableArrayList("items", items);
        state.set("today_requests", saved);
        state.set("today_request_sequence", 2L);
        var adapter = new TodayRequestSavedStateAdapter(state);
        var pending = adapter.restore();
        assertEquals(List.of("today-request-25", "today-request-old", "today-request-3"),
                pending.stream().map(request -> request.id).toList());
        adapter.save(pending.acknowledge("today-request-25"));
        var reopened = new TodayRequestSavedStateAdapter(state);
        assertEquals(2, reopened.restore().size());
        assertEquals("today-request-26", reopened.nextId());
    }

    @Test public void obsoleteMoveDialogIsSkippedWithoutLosingTheNextMenu() {
        var state = new SavedStateHandle();
        var adapter = new TodayRequestSavedStateAdapter(state);
        var target = TaskActionTarget.of("task", TodayItemTarget.occurrence("occ"), "Titel",
                TaskSlot.MORNING, false, false);
        adapter.save(List.of(
                TodayRequest.task("old", TodayRequest.Kind.TASK_MENU, target),
                TodayRequest.task("next", TodayRequest.Kind.TASK_MENU, target)));
        Bundle saved = state.get("today_requests");
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        items.get(0).putString("kind", "CHOOSE_MOVE");
        List<TodayRequest> restored = adapter.restore();
        assertEquals(1, restored.size());
        assertEquals("next", restored.get(0).id);
        assertEquals(TodayRequest.Kind.TASK_MENU, restored.get(0).kind);
    }

    @Test public void invalidDayDropsOnlyItsOwnRequest() {
        var state = new SavedStateHandle();
        var adapter = new TodayRequestSavedStateAdapter(state);
        var target = TaskActionTarget.of("task", TodayItemTarget.occurrence("occ"), "Titel",
                TaskSlot.MORNING, false, false);
        LocalDate day = LocalDate.of(2026, 11, 28);
        adapter.save(List.of(TodayRequest.endDay("first", target, day),
                TodayRequest.endDay("bad", target, day), TodayRequest.endDay("last", target, day)));
        Bundle saved = state.get("today_requests");
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        items.get(1).putString("requested_day", "2026-02-31");
        List<TodayRequest> restored = adapter.restore();
        assertEquals(List.of("first", "last"), restored.stream().map(value -> value.id).toList());
        assertEquals(day, restored.get(1).requestedDay);
    }

    @Test public void equalIdsRetainTheirPlacementKindAndAnUntypedMenuCannotTargetAnotherExecution() {
        var state = new SavedStateHandle();
        var adapter = new TodayRequestSavedStateAdapter(state);
        List<TodayRequest> requests = new ArrayList<>();
        for (var item : List.of(TodayItemTarget.task("id"), TodayItemTarget.flowTaskSheet("id"),
                TodayItemTarget.occurrence("id"), TodayItemTarget.occurrence("bad"))) {
            var target = TaskActionTarget.of("task", item, "Titel", TaskSlot.MORNING, false, false);
            requests.add(TodayRequest.task(item.key(), TodayRequest.Kind.TASK_MENU, target));
        }
        adapter.save(requests);
        Bundle saved = state.get("today_requests");
        ArrayList<Bundle> items = saved.getParcelableArrayList("items");
        assertEquals(List.of("TASK:id", "FLOW_TASK_SHEET:id", "OCCURRENCE:id", "OCCURRENCE:bad"),
                adapter.restore().stream().map(request -> request.target.item.key()).toList());
        items.get(1).remove("target_kind");
        items.get(3).putString("target_kind", "unknown");
        assertEquals(List.of("TASK:id", "OCCURRENCE:id"),
                adapter.restore().stream().map(request -> request.target.item.key()).toList());
    }
}
