package de.thonktank.autosecretary.presentation.alltasks;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;

import de.thonktank.autosecretary.R;

public final class AllTasksRequestHost {
    private final Activity activity;
    private final AllTasksActionSink actions;
    private final Runnable rejectPendingDrop;
    private String handledRequestId;

    public AllTasksRequestHost(Activity activity, AllTasksActionSink actions, Runnable rejectPendingDrop) {
        this.activity = activity;
        this.actions = actions;
        this.rejectPendingDrop = rejectPendingDrop;
    }

    public void show(AllTasksRequest request) {
        if (request == null || request.id.equals(handledRequestId)) return;
        handledRequestId = request.id;
        if (request.kind == AllTasksRequest.Kind.ERROR) {
            rejectPendingDrop.run();
            new AlertDialog.Builder(activity).setTitle(R.string.error_title)
                    .setMessage(request.message).setPositiveButton(R.string.okay,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
        } else if (request.kind == AllTasksRequest.Kind.INFO) {
            Toast.makeText(activity, request.message, Toast.LENGTH_LONG).show();
            acknowledgeRequest(request.id);
        } else if (request.kind == AllTasksRequest.Kind.CONFIRM_DELETE
                && request.taskId != null) {
            new AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.delete_task_title, request.title))
                    .setMessage(R.string.delete_task_loss)
                    .setNegativeButton(R.string.keep,
                            (dialog, which) -> acknowledgeRequest(request.id))
                    .setPositiveButton(R.string.delete, (dialog, which) -> {
                        handledRequestId = null;
                        actions.emit(AllTasksAction.confirmDelete(request.id));
                    }).setOnCancelListener(
                            dialog -> acknowledgeRequest(request.id)).show();
        } else acknowledgeRequest(request.id);
    }

    private void acknowledgeRequest(String requestId) {
        if (requestId.equals(handledRequestId)) handledRequestId = null;
        actions.emit(AllTasksAction.acknowledgeRequest(requestId));
    }
}
