package de.thonktank.autosecretary.ui.today;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.Toast;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.editor.StepEditorComposeHostView;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayRequest;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Owns the visible Android window for the current Today draft or request. */
public final class TodayDialogHost {
    private static final String VISIBLE_TODAY_REQUEST = "main.visibleTodayRequest";
    private final Activity activity;
    private final StepNoteDialog stepNoteDialog;
    private final StepEditorComposeHostView stepEditor;
    private final TodayViewModel todayViewModel;
    private final TaskManagementActionSink taskManagementActions;
    private final Function<String, SwipeHeader> taskHeader;
    private final Runnable rejectPendingDrop;
    private final Runnable requestTimerPermissions;
    private String handledRequestId;
    private AlertDialog todayRequestWindow;

    public TodayDialogHost(Activity activity, StepEditorComposeHostView stepEditor,
                           TodayViewModel todayViewModel, TaskManagementActionSink taskManagementActions,
                           Function<String, SwipeHeader> taskHeader, Runnable rejectPendingDrop,
                           Runnable requestTimerPermissions,
                           Bundle savedState) {
        this.activity = activity;
        this.stepEditor = stepEditor;
        this.todayViewModel = todayViewModel;
        this.taskManagementActions = taskManagementActions;
        this.taskHeader = taskHeader;
        this.rejectPendingDrop = rejectPendingDrop;
        this.requestTimerPermissions = requestTimerPermissions;
        stepNoteDialog = new StepNoteDialog(activity, todayViewModel);
        if (savedState != null) handledRequestId = savedState.getString(VISIBLE_TODAY_REQUEST);
    }

    public void render(boolean available, DayPalette palette) {
        todayViewModel.setStepDialogsAvailable(available);
        TodayScreenState current = todayViewModel.state().getValue();
        TodayRequest first = current.firstRequest();
        if (first == null || !first.id.equals(handledRequestId)) {
            handledRequestId = null;
            if (todayRequestWindow != null) {
                todayRequestWindow.dismiss();
                todayRequestWindow = null;
            }
        }
        boolean showDraft = available && current.stepDialog != null && handledRequestId == null;
        stepNoteDialog.bind(showDraft ? current.stepNoteDraft() : null);
        stepEditor.bind(showDraft ? current.stepEditDraft() : null, palette, todayViewModel);
        if (!showDraft) handleTodayRequest(first, current);
    }

    private void handleTodayRequest(TodayRequest request, TodayScreenState todayState) {
        if (request == null) return;
        // A restored request retains its place in front, but needs a window from the new host.
        if (request.id.equals(handledRequestId) && todayRequestWindow != null
                && todayRequestWindow.isShowing()) return;
        handledRequestId = request.id;
        if (request.kind == TodayRequest.Kind.ERROR) {
            rejectPendingDrop.run();
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.error_title)
                    .setMessage(request.message)
                    .setPositiveButton(R.string.okay,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.INFO) {
            Toast.makeText(activity, request.message, Toast.LENGTH_LONG).show();
            acknowledgeRequest(request.id);
        } else if (request.kind == TodayRequest.Kind.TASK_MENU) {
            var header = taskHeader.apply(request.target.item.key());
            var entries = new ArrayList<>(List.of(activity.getString(R.string.task_edit),
                    activity.getString(R.string.task_move), activity.getString(R.string.task_delete), activity.getString(R.string.task_priority)));
            var gestures = new ArrayList<SwipeHeader.Action>();
            if (header != null && header.right() != null) gestures.add(header.right());
            if (header != null && header.left() != null) gestures.add(header.left());
            for (var gesture : gestures) entries.add(activity.getString(gesture.label()));
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(request.title)
                    .setItems(entries.toArray(new String[0]),
                            (dialog, which) -> {
                                if (which == 0) todayViewModel.dispatch(
                                        TodayAction.editTask(request.id));
                                else if (which == 1) todayViewModel.dispatch(
                                        TodayAction.requestMoveTask(request.id));
                                else if (which == 2) todayViewModel.dispatch(
                                        TodayAction.requestDeleteTask(request.id));
                                else if (which >= 4) {
                                    acknowledgeRequest(request.id);
                                    gestures.get(which - 4).perform().run();
                                } else {
                                    acknowledgeRequest(request.id);
                                    TaskListControls.choosePriority(activity,
                                            TaskId.of(request.target.taskId),
                                            taskManagementActions);
                                }
                            })
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CHOOSE_MOVE) {
            TaskSlot[] slots = TaskSlot.values();
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.task_move)
                    .setSingleChoiceItems(slotLabels(), request.target.slot.ordinal(),
                            (dialog, which) -> {
                                todayViewModel.dispatch(TodayAction.moveTask(
                                        request.id, slots[which]));
                                dialog.dismiss();
                            })
                    .setNegativeButton(R.string.cancel,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CONFIRM_DELETE) {
            String loss = request.routine ? activity.getString(R.string.delete_routine_loss)
                    : activity.getString(R.string.delete_task_loss);
            todayRequestWindow = new AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.delete_task_title, request.title))
                    .setMessage(loss)
                    .setNegativeButton(R.string.keep,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.delete, (dialog, which) ->
                            todayViewModel.dispatch(
                                    TodayAction.confirmDeleteTask(request.id)))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CONFIRM_CLOSE) {
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.close_task_title)
                    .setMessage(activity.getString(R.string.close_task_message, request.title))
                    .setNegativeButton(R.string.cancel,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.condition_met, (dialog, which) ->
                            todayViewModel.dispatch(
                                    TodayAction.confirmCloseTask(request.id)))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CONFIRM_END_DAY) {
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.today_end_day_question)
                    .setMessage(activity.getString(todayState.today().otherTasks.stream().anyMatch(task ->
                            task.row.actionTarget.item.key().equals(request.target.item.key()) && task.hasDeferredSteps)
                            ? R.string.today_end_day_continue : R.string.today_end_day_message, request.title))
                    .setNegativeButton(R.string.cancel, (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.today_end_day, (dialog, which) ->
                            todayViewModel.dispatch(TodayAction.confirmEndDay(request.id)))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS) {
            todayRequestWindow = new AlertDialog.Builder(activity)
                    .setTitle(R.string.timer_permission_title)
                    .setMessage(R.string.timer_permission_message)
                    .setNegativeButton(R.string.continue_action,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.timer_permission_open, (dialog, which) -> {
                        if (consumeTodayRequest(request.id,
                                TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS))
                            requestTimerPermissions.run();
                    })
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else acknowledgeRequest(request.id);
    }

    private void acknowledgeRequest(String requestId) {
        if (requestId.equals(handledRequestId)) handledRequestId = null;
        todayViewModel.dispatch(TodayAction.acknowledgeRequest(requestId));
    }

    private boolean consumeTodayRequest(String requestId, TodayRequest.Kind kind) {
        TodayRequest pending = todayViewModel.state().getValue().request(requestId);
        if (pending == null || pending.kind != kind) return false;
        acknowledgeRequest(requestId);
        return true;
    }

    private String[] slotLabels() {
        return new String[]{activity.getString(R.string.slot_morning), activity.getString(R.string.slot_midday),
                activity.getString(R.string.slot_evening), activity.getString(R.string.slot_later)};
    }

    public void saveInstanceState(Bundle outState) {
        if (todayRequestWindow != null && todayRequestWindow.isShowing() && handledRequestId != null)
            outState.putString(VISIBLE_TODAY_REQUEST, handledRequestId);
    }

    public void dismiss() {
        stepNoteDialog.dismiss();
        if (todayRequestWindow != null) todayRequestWindow.dismiss();
    }
}
