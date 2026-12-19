package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.today.TodayAgenda;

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

    public static AssistantDay from(TodayAgenda agenda, String selectedKey) {
        List<Item> entries = new ArrayList<>();
        for (var row : agenda.items) {
            List<String> steps = new ArrayList<>();
            for (var step : row.steps) if (!step.done) steps.add(step.title);
            entries.add(new Item(row.key, row.title, steps));
        }
        return new AssistantDay(agenda.date(), entries, selectedKey);
    }
}
