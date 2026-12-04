package de.thonktank.autosecretary.presentation.management;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;

import de.thonktank.autosecretary.R;

public final class TaskManagementRequestHost {
    private final Activity activity;
    private final TaskManagementActionSink actions;
    private final Runnable rejectPendingDrop;
    private String handledRequestId;

    public TaskManagementRequestHost(Activity activity, TaskManagementActionSink actions, Runnable rejectPendingDrop) {
        this.activity = activity;
        this.actions = actions;
        this.rejectPendingDrop = rejectPendingDrop;
    }

    public void show(TaskManagementRequest request) {
        if (request == null || request.id.equals(handledRequestId)) return;
        handledRequestId = request.id;
        if (request.kind == TaskManagementRequest.Kind.ERROR) {
            rejectPendingDrop.run();
            new AlertDialog.Builder(activity).setTitle(R.string.error_title)
                    .setMessage(request.message).setPositiveButton(R.string.okay,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == TaskManagementRequest.Kind.INFO) {
            Toast.makeText(activity, request.message, Toast.LENGTH_LONG).show();
            acknowledgeRequest(request.id);
        } else if (request.kind == TaskManagementRequest.Kind.CONFIRM_DELETE
                && request.taskId != null) {
            new AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.delete_task_title, request.title))
                    .setMessage(R.string.delete_task_loss)
                    .setNegativeButton(R.string.keep,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.delete, (dialog, which) -> {
                        handledRequestId = null;
                        actions.emit(TaskManagementAction.confirmDelete(request.id));
                    }).setOnCancelListener(
                            dialog -> acknowledgeRequest(request.id)).show();
        } else acknowledgeRequest(request.id);
    }

    private void acknowledgeRequest(String requestId) {
        if (requestId.equals(handledRequestId)) handledRequestId = null;
        actions.emit(TaskManagementAction.acknowledgeRequest(requestId));
    }
}
