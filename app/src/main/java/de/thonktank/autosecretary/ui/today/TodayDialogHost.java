package de.thonktank.autosecretary.ui.today;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.Toast;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.editor.StepEditorComposeHostView;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayRequest;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;

import java.util.ArrayList;
import java.util.function.Function;

/** Owns the visible Android window for the current Today draft or request. */
public final class TodayDialogHost {
    private static final String VISIBLE_TODAY_REQUEST = "main.visibleTodayRequest";
    private final Activity activity;
    private final StepEditorComposeHostView stepEditor;
    private final TodayViewModel todayViewModel;
    private final TaskManagementActionSink taskManagementActions;
    private final Function<String, TaskHeaderActions> taskHeader;
    private final Runnable rejectPendingDrop;
    private final Runnable requestTimerPermissions;
    private String handledRequestId;
    private AlertDialog todayRequestWindow;

    public TodayDialogHost(Activity activity, StepEditorComposeHostView stepEditor,
                           TodayViewModel todayViewModel, TaskManagementActionSink taskManagementActions,
                           Function<String, TaskHeaderActions> taskHeader, Runnable rejectPendingDrop,
                           Runnable requestTimerPermissions,
                           Bundle savedState) {
        this.activity = activity;
        this.stepEditor = stepEditor;
        this.todayViewModel = todayViewModel;
        this.taskManagementActions = taskManagementActions;
        this.taskHeader = taskHeader;
        this.rejectPendingDrop = rejectPendingDrop;
        this.requestTimerPermissions = requestTimerPermissions;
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
        stepEditor.bind(showDraft ? current.stepDialog : null, palette, todayViewModel);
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
            var gestures = taskHeader.apply(request.target.item.key());
            var entries = new ArrayList<SwipeHeader.Action>();
            entries.add(new SwipeHeader.Action(R.string.task_edit,
                    () -> todayViewModel.dispatch(new TodayAction.EditTask(request.id))));
            entries.add(new SwipeHeader.Action(R.string.task_delete,
                    () -> todayViewModel.dispatch(new TodayAction.RequestDeleteTask(request.id))));
            entries.add(new SwipeHeader.Action(R.string.task_priority, () -> {
                acknowledgeRequest(request.id);
                TaskListControls.choosePriority(activity, TaskId.of(request.target.taskId),
                        taskManagementActions);
            }));
            if (gestures != null) {
                for (var gesture : new SwipeHeader.Action[]{gestures.right, gestures.left}) {
                    if (gesture != null) entries.add(new SwipeHeader.Action(gesture.label(), () -> {
                        acknowledgeRequest(request.id);
                        gesture.perform().run();
                    }));
                }
            }
            String[] labels = new String[entries.size()];
            for (int i = 0; i < entries.size(); i++)
                labels[i] = activity.getString(entries.get(i).label());
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(request.title)
                    .setItems(labels, (dialog, which) -> entries.get(which).perform().run())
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
                                    new TodayAction.ConfirmDeleteTask(request.id)))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CONFIRM_CLOSE) {
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.close_task_title)
                    .setMessage(activity.getString(R.string.close_task_message, request.title))
                    .setNegativeButton(R.string.cancel,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.condition_met, (dialog, which) ->
                            todayViewModel.dispatch(
                                    new TodayAction.ConfirmCloseTask(request.id)))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TodayRequest.Kind.CONFIRM_END_DAY) {
            var execution = todayState.today().execution(request.target.item.key(), TaskListScope.ALL);
            todayRequestWindow = new AlertDialog.Builder(activity).setTitle(R.string.today_end_day_question)
                    .setMessage(activity.getString(execution != null && execution.hasDeferredSteps
                            ? R.string.today_end_day_continue : R.string.today_end_day_message, request.title))
                    .setNegativeButton(R.string.cancel, (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.today_end_day, (dialog, which) ->
                            todayViewModel.dispatch(new TodayAction.ConfirmEndDay(request.id)))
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
        todayViewModel.dispatch(new TodayAction.AcknowledgeRequest(requestId));
    }

    private boolean consumeTodayRequest(String requestId, TodayRequest.Kind kind) {
        TodayRequest pending = todayViewModel.state().getValue().request(requestId);
        if (pending == null || pending.kind != kind) return false;
        acknowledgeRequest(requestId);
        return true;
    }

    public void saveInstanceState(Bundle outState) {
        if (todayRequestWindow != null && todayRequestWindow.isShowing() && handledRequestId != null)
            outState.putString(VISIBLE_TODAY_REQUEST, handledRequestId);
    }

    public void dismiss() {
        if (todayRequestWindow != null) todayRequestWindow.dismiss();
    }
}
