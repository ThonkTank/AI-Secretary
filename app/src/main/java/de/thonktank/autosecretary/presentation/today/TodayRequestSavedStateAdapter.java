package de.thonktank.autosecretary.presentation.today;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.presentation.SavedRequests;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;

/** Validated process-state boundary for pending Today host work. */
final class TodayRequestSavedStateAdapter extends SavedRequests<TodayRequest> {
    private static final String KIND = "kind";
    private static final String MESSAGE = "message";
    private static final String TASK_ID = "task_id";
    private static final String OCCURRENCE_ID = "occurrence_id";
    private static final String TARGET_KIND = "target_kind";
    private static final String TITLE = "title";
    private static final String SLOT = "slot";
    private static final String ROUTINE = "routine";
    private static final String TERMINAL = "terminal";

    TodayRequestSavedStateAdapter(SavedStateHandle state) {
        super(state, "today_requests", "today_request_sequence", "today-request-");
    }

    @Override protected void write(Bundle item, TodayRequest request) {
        item.putString(KIND, request.kind.name());
        item.putString(MESSAGE, request.message);
        item.putString(TASK_ID, request.taskId);
        item.putString(TITLE, request.title);
        item.putBoolean(ROUTINE, request.routine);
        if (request.requestedDay != null) item.putString("requested_day", request.requestedDay.toString());
        if (request.target != null) {
            item.putString(OCCURRENCE_ID, request.target.item.id);
            item.putString(TARGET_KIND, request.target.item.kind.name());
            item.putString(SLOT, request.target.slot.name());
            item.putBoolean(TERMINAL, request.target.terminalCondition);
        }
    }

    @Override protected TodayRequest read(String id, Bundle item) {
        TodayRequest.Kind kind = TodayRequest.Kind.valueOf(item.getString(KIND));
        if (kind == TodayRequest.Kind.ERROR || kind == TodayRequest.Kind.INFO)
            return TodayRequest.feedback(id, kind, item.getString(MESSAGE));
        if (kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS)
            return TodayRequest.timerPermissions(id);
        if (kind == TodayRequest.Kind.CONFIRM_CLOSE)
            return TodayRequest.close(id, item.getString(TASK_ID), item.getString(TITLE));
        // Old menus lack the type needed to distinguish a task, a flow sheet and an occurrence.
        // Skip that one transient request, preserving subsequent entries and their sequence.
        if (kind == TodayRequest.Kind.TASK_MENU && item.getString(TARGET_KIND) == null)
            throw new IllegalArgumentException("Menu without a placement kind");
        TaskActionTarget target = TaskActionTarget.of(item.getString(TASK_ID),
                target(item), item.getString(TITLE),
                TaskSlot.valueOf(item.getString(SLOT)), item.getBoolean(ROUTINE),
                item.getBoolean(TERMINAL));
        if (kind != TodayRequest.Kind.CONFIRM_END_DAY) return TodayRequest.task(id, kind, target);
        try {
            return TodayRequest.endDay(id, target, java.time.LocalDate.parse(item.getString("requested_day")));
        } catch (java.time.format.DateTimeParseException invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private static TodayItemTarget target(Bundle item) {
        String id = item.getString(OCCURRENCE_ID);
        String kind = item.getString(TARGET_KIND);
        if (kind == null) return TodayItemTarget.occurrence(id);
        return new TodayItemTarget(TodayPlacement.Kind.valueOf(kind), id);
    }
}
