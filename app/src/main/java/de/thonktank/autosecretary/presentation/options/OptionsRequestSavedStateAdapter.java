package de.thonktank.autosecretary.presentation.options;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.presentation.SavedRequests;

import de.thonktank.autosecretary.update.application.VerifiedUpdate;
import de.thonktank.autosecretary.update.domain.ReleaseMetadata;
import de.thonktank.autosecretary.update.domain.UpdateFailure;
import de.thonktank.autosecretary.update.domain.UpdateInfo;

import java.io.File;

/** Explicit process-state boundary for options host work. */
final class OptionsRequestSavedStateAdapter extends SavedRequests<OptionsRequest> {
    private static final String KIND = "kind";
    private static final String MESSAGE = "message";
    private static final String ERROR_KIND = "error_kind";
    private static final String VERSION_CODE = "version_code";
    private static final String VERSION_NAME = "version_name";
    private static final String PACKAGE_NAME = "package_name";
    private static final String APK_ASSET = "apk_asset";
    private static final String APK_SIZE = "apk_size";
    private static final String APK_SHA = "apk_sha";
    private static final String SIGNER_SHA = "signer_sha";
    private static final String COMMIT_SHA = "commit_sha";
    private static final String APK_URL = "apk_url";
    private static final String VERIFIED_PATH = "verified_path";

    OptionsRequestSavedStateAdapter(SavedStateHandle state) {
        super(state, "options_requests", "options_request_sequence", "options:");
    }

    @Override protected void write(Bundle item, OptionsRequest request) {
        item.putString(KIND, request.kind.name());
        item.putString(MESSAGE, request.message);
        item.putString(ERROR_KIND, request.errorKind == null
                ? null : request.errorKind.name());
        if (request.update != null) encodeUpdate(item, request.update);
        if (request.verified != null)
            item.putString(VERIFIED_PATH, request.verified.apk.getAbsolutePath());
    }

    @Override protected OptionsRequest read(String id, Bundle item) {
        OptionsRequest.Kind kind = OptionsRequest.Kind.valueOf(item.getString(KIND));
        try {
            return switch (kind) {
                case REQUEST_CALENDAR_PERMISSION, OPEN_APP_SETTINGS, OPEN_FLOW_SETUP, OPEN_FLOW_RUNS ->
                        OptionsRequest.system(id, kind);
                case UPDATE_AVAILABLE -> OptionsRequest.available(id, decodeUpdate(item));
                case INSTALL_UPDATE -> OptionsRequest.install(id, VerifiedUpdate.fromVerifiedFile(
                        decodeUpdate(item), new File(item.getString(VERIFIED_PATH))));
                case UPDATE_ERROR -> OptionsRequest.error(id, UpdateFailure.Kind.valueOf(
                        item.getString(ERROR_KIND)), item.getString(MESSAGE));
            };
        } catch (UpdateFailure invalid) {
            throw new IllegalArgumentException(invalid);
        }
    }

    private static void encodeUpdate(Bundle target, UpdateInfo update) {
        ReleaseMetadata metadata = update.metadata();
        target.putLong(VERSION_CODE, metadata.versionCode);
        target.putString(VERSION_NAME, metadata.versionName);
        target.putString(PACKAGE_NAME, metadata.packageName);
        target.putString(APK_ASSET, metadata.apkAsset);
        target.putLong(APK_SIZE, metadata.apkSizeBytes);
        target.putString(APK_SHA, metadata.sha256);
        target.putString(SIGNER_SHA, metadata.signerSha256);
        target.putString(COMMIT_SHA, metadata.commitSha);
        target.putString(APK_URL, update.apkUri().toString());
    }

    private static UpdateInfo decodeUpdate(Bundle source) throws UpdateFailure {
        ReleaseMetadata metadata = ReleaseMetadata.create(source.getLong(VERSION_CODE),
                source.getString(VERSION_NAME), source.getString(PACKAGE_NAME),
                source.getString(APK_ASSET), source.getLong(APK_SIZE),
                source.getString(APK_SHA), source.getString(SIGNER_SHA),
                source.getString(COMMIT_SHA));
        return UpdateInfo.from(metadata, source.getString(APK_URL));
    }
}
