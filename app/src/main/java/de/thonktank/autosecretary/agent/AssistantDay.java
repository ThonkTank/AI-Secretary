package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Day context follows the same execution visibility and order as the user's Today queue. */
public final class AssistantDay {
    public final LocalDate date;
    public final List<Item> items;
    public final String selectedKey;

    public AssistantDay(LocalDate date, List<Item> items, String selectedKey) {
        this.date = date;
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.selectedKey = selectedKey;
    }

    public static final class Item {
        public final String key;
        public final String title;
        public final List<String> openSteps;

        public Item(String key, String title, List<String> openSteps) {
            this.key = key;
            this.title = title;
            this.openSteps = Collections.unmodifiableList(new ArrayList<>(openSteps));
        }
    }

    public static AssistantDay from(Dashboard dashboard, LocalDate date, String selectedKey) {
        List<Item> entries = new ArrayList<>();
        for (TodayQueue.Entry row : TodayQueue.visible(dashboard, date)) {
            List<String> steps = new ArrayList<>();
            String title;
            if (row.sheet != null) {
                title = row.sheet.task.title;
                for (var entry : row.sheet.entries) steps.add(entry.title);
            } else {
                title = row.task.task.title;
                for (var step : row.task.steps) if (!step.done) steps.add(step.text);
            }
            entries.add(new Item(row.key(), title, steps));
        }
        return new AssistantDay(date, entries, selectedKey);
    }
}
