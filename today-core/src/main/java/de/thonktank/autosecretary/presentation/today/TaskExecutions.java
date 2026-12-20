package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.presentation.today.TodayUiModel.OpenTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Both scopes share execution positions. All restores held steps in place, then appends absent work. */
final class TaskExecutions {
    private final Map<String, Integer> positions = new HashMap<>();
    final List<OpenTask> today;
    final List<OpenTask> all;
    private final Set<String> repeatedToday;
    private final Set<String> repeatedAll;

    TaskExecutions(List<OpenTask> visible, List<OpenTask> alternatives) {
        today = Collections.unmodifiableList(new ArrayList<>(visible));
        for (int i = 0; i < today.size(); i++) positions.put(today.get(i).key(), i);
        repeatedToday = repeated(today);
        if (alternatives.isEmpty()) {
            all = today;
            repeatedAll = repeatedToday;
            return;
        }

        var complete = new ArrayList<>(today);
        for (var task : alternatives) {
            Integer position = positions.putIfAbsent(task.key(), complete.size());
            if (position == null) complete.add(task);
            else complete.set(position, task);
        }
        all = Collections.unmodifiableList(complete);
        repeatedAll = all.size() == today.size() ? repeatedToday : repeated(all);
    }

    private static Set<String> repeated(List<OpenTask> rows) {
        var seen = new HashSet<String>();
        var multiple = new HashSet<String>();
        for (var task : rows) if (!seen.add(task.row.taskId)) multiple.add(task.row.taskId);
        return multiple;
    }

    boolean multiple(String taskId, TaskListScope scope) {
        return (scope == TaskListScope.ALL ? repeatedAll : repeatedToday).contains(taskId);
    }

    OpenTask find(String key, TaskListScope scope) {
        Integer position = positions.get(key);
        var rows = scope == TaskListScope.ALL ? all : today;
        return position == null || position >= rows.size() ? null : rows.get(position);
    }
}
