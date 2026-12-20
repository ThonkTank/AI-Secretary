package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class TodayActionRecorder implements TodayActionSink {
    private final List<TodayAction> todayActions = new ArrayList<>();

    @Override public void emit(TodayAction action) {
        todayActions.add(action);
    }

    List<TodayAction> todayActions() {
        return Collections.unmodifiableList(todayActions);
    }

    <T extends TodayAction> T lastToday(Class<T> type) {
        for (int index = todayActions.size() - 1; index >= 0; index--) {
            TodayAction action = todayActions.get(index);
            if (type.isInstance(action)) return type.cast(action);
        }
        return null;
    }
}
