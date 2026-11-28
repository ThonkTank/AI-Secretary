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
}
