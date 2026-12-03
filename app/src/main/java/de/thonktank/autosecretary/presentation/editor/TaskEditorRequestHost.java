package de.thonktank.autosecretary.presentation.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;

import de.thonktank.autosecretary.FlowSetupActivity;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.TaskEditorRequest;

import java.util.function.Consumer;

public final class TaskEditorRequestHost {
    private final Activity activity;
    private final Consumer<String> acknowledge;
    private String handledRequestId;

    public TaskEditorRequestHost(Activity activity, Consumer<String> acknowledge) {
        this.activity = activity;
        this.acknowledge = acknowledge;
    }

    public void show(TaskEditorRequest request) {
        if (request == null) {
            handledRequestId = null;
            return;
        }
        if (request.id.equals(handledRequestId)) return;
        handledRequestId = request.id;
        if (request.flowTaskId != null) {
            activity.startActivity(new Intent(activity, FlowSetupActivity.class)
                    .putExtra(FlowSetupActivity.TASK_ID, request.flowTaskId));
            acknowledgeRequest(request.id);
            return;
        }
        new AlertDialog.Builder(activity).setTitle(request.notice
                        ? R.string.editor_legacy_flow_removed_title : R.string.error_title)
                .setMessage(request.message).setPositiveButton(R.string.okay,
                        (dialog, which) -> acknowledgeRequest(request.id))
                .setOnCancelListener(dialog -> acknowledgeRequest(request.id)).show();
    }

    private void acknowledgeRequest(String requestId) {
        if (requestId.equals(handledRequestId)) handledRequestId = null;
        acknowledge.accept(requestId);
    }
}
