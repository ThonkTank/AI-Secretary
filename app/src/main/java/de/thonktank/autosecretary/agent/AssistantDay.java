package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Day context follows the same execution visibility and order as the user's Today queue. */
public record AssistantDay(LocalDate date, List<Item> items, String selectedKey) {
    public record Item(String key, String title, List<String> openSteps) {}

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
