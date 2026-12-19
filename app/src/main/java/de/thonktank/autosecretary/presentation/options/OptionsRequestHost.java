package de.thonktank.autosecretary.presentation.options;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import de.thonktank.autosecretary.FlowRunsActivity;
import de.thonktank.autosecretary.FlowSetupActivity;
import de.thonktank.autosecretary.update.presentation.UpdateDialogs;
import de.thonktank.autosecretary.update.presentation.UpdatePlatform;

/** Presents settings requests until the ViewModel acknowledges the Android result. */
public final class OptionsRequestHost {
    private final Activity activity;
    private final OptionsViewModel optionsViewModel;
    private final UpdateDialogs updateDialogs;
    private final UpdatePlatform updatePlatform;
    private final Runnable requestCalendarPermission;
    private String handledRequestId;

    public OptionsRequestHost(Activity activity, OptionsViewModel optionsViewModel,
                              UpdateDialogs updateDialogs, UpdatePlatform updatePlatform,
                              Runnable requestCalendarPermission) {
        this.activity = activity;
        this.optionsViewModel = optionsViewModel;
        this.updateDialogs = updateDialogs;
        this.updatePlatform = updatePlatform;
        this.requestCalendarPermission = requestCalendarPermission;
    }

    public String pendingInstallSettingsId() {
        return optionsViewModel.pendingInstallSettingsId();
    }

    public void installPermissionReturned(String requestId) {
        if (requestId == null || !requestId.equals(pendingInstallSettingsId())) return;
        optionsViewModel.dispatch(OptionsAction.installPermissionResult(
                requestId, updatePlatform.canInstallPackages()));
    }

    public void show(OptionsRequest request) {
        if (request == null) {
            handledRequestId = null;
            return;
        }
        if (request.id.equals(handledRequestId)) return;
        handledRequestId = request.id;
        if (request.kind == OptionsRequest.Kind.REQUEST_CALENDAR_PERMISSION) {
            requestCalendarPermission.run();
            acknowledgeRequest(request.id);
        } else if (request.kind == OptionsRequest.Kind.OPEN_APP_SETTINGS) {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName())));
            acknowledgeRequest(request.id);
        } else if (request.kind == OptionsRequest.Kind.OPEN_FLOW_SETUP) {
            activity.startActivity(new Intent(activity, FlowSetupActivity.class));
            acknowledgeRequest(request.id);
        } else if (request.kind == OptionsRequest.Kind.OPEN_FLOW_RUNS) {
            activity.startActivity(new Intent(activity, FlowRunsActivity.class));
            acknowledgeRequest(request.id);
        } else if (request.kind == OptionsRequest.Kind.UPDATE_AVAILABLE
                && request.update != null) {
            updateDialogs.showAvailable(request.update,
                    () -> optionsViewModel.dispatch(OptionsAction.updatePostponed(
                            request.id, request.update)),
                    () -> optionsViewModel.dispatch(OptionsAction.updateAccepted(
                            request.id, request.update)),
                    () -> acknowledgeRequest(request.id));
        } else if (request.kind == OptionsRequest.Kind.INSTALL_UPDATE
                && request.verified != null) {
            if (request.id.equals(pendingInstallSettingsId())) return;
            if (updatePlatform.canInstallPackages()) {
                if (updatePlatform.openInstaller(request.verified))
                    acknowledgeRequest(request.id);
                else optionsViewModel.dispatch(OptionsAction.installerFailed(request.id));
            } else {
                updateDialogs.showInstallPermission(() -> {
                    if (optionsViewModel.beginInstallSettings(request.id)
                            && !updatePlatform.openInstallSettings(request.id))
                        optionsViewModel.dispatch(OptionsAction.installerFailed(request.id));
                }, () -> acknowledgeRequest(request.id));
            }
        } else if (request.kind == OptionsRequest.Kind.UPDATE_ERROR) {
            updateDialogs.showError(request.message, () -> {
                updatePlatform.openReleases();
                acknowledgeRequest(request.id);
            }, () -> acknowledgeRequest(request.id));
        } else acknowledgeRequest(request.id);
    }

    private void acknowledgeRequest(String requestId) {
        if (requestId.equals(handledRequestId)) handledRequestId = null;
        optionsViewModel.dispatch(OptionsAction.acknowledgeRequest(requestId));
    }
}
