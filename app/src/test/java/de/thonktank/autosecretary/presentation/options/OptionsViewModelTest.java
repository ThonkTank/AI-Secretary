package de.thonktank.autosecretary.presentation.options;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.lifecycle.SavedStateHandle;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.CalendarPermissionStatus;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.CalendarUiState;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource;
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource;
import de.thonktank.autosecretary.TestClockSignals;
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.data.preferences.UiThemeMode;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.update.application.UpdateExecutor;
import de.thonktank.autosecretary.update.application.UpdatePreferences;
import de.thonktank.autosecretary.update.application.UpdateRepository;
import de.thonktank.autosecretary.update.application.VerifiedUpdate;
import de.thonktank.autosecretary.update.domain.ReleaseMetadata;
import de.thonktank.autosecretary.update.domain.UpdateCheckResult;
import de.thonktank.autosecretary.update.domain.UpdateFailure;
import de.thonktank.autosecretary.update.domain.UpdateInfo;
import de.thonktank.autosecretary.update.presentation.UpdateUiState;
import de.thonktank.autosecretary.update.presentation.UpdateDialogs;
import de.thonktank.autosecretary.update.presentation.UpdatePlatform;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class OptionsViewModelTest {
    private Context context;
    private AppDatabase database;
    private UiPreferences uiPreferences;
    private CalendarInvalidationSource calendarInvalidations;
    private PresentationInvalidationSource invalidations;
    private FakeRepository repository;
    private FakeUpdatePreferences updatePreferences;
    private AtomicLong now;
    private AtomicInteger reported;
    private AtomicInteger calendarLoads;
    private Runnable minuteTick;
    private CalendarResult calendarResult = new CalendarResult.Success(Collections.emptyList());
    private SavedStateHandle savedState;
    private OptionsViewModel viewModel;

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteSharedPreferences("forest_ui");
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries().setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run).build();
        uiPreferences = new UiPreferences(context, new NoOpLogger());
        repository = new FakeRepository(context);
        updatePreferences = new FakeUpdatePreferences();
        now = new AtomicLong(1_000_000L);
        reported = new AtomicInteger();
        calendarLoads = new AtomicInteger();
        savedState = new SavedStateHandle();
        viewModel = create(savedState);
    }

    @After public void tearDown() {
        if (viewModel != null) viewModel.onCleared();
        if (invalidations != null) invalidations.close();
        database.close();
        context.deleteSharedPreferences("forest_ui");
    }

    @Test public void preferencesAndPermissionHaveOneAtomicOptionsState() {
        int loadsBefore = calendarLoads.get();
        uiPreferences.setThemeMode(UiThemeMode.DARK);
        uiPreferences.setFocusStepLimit(FocusStepLimit.THREE);
        viewModel.dispatch(OptionsAction.restTimerDefaultChanged(75));

        assertEquals(UiThemeMode.DARK, state().themeMode);
        assertEquals(FocusStepLimit.THREE, state().focusStepLimit);
        assertEquals(75, state().restTimerDefaultSeconds);
        assertEquals(75, uiPreferences.restTimerDefaultSeconds());
        assertEquals(DayPalette.at(LocalTime.NOON, DayPalette.Mode.DARK).background,
                state().palette.background);
        assertEquals(loadsBefore, calendarLoads.get());

        viewModel.dispatch(OptionsAction.permissionObserved(false, false));
        assertEquals(CalendarPermissionStatus.REQUESTABLE, state().calendarPermission);
        viewModel.dispatch(OptionsAction.calendarPermissionSelected());
        assertEquals(OptionsRequest.Kind.REQUEST_CALENDAR_PERMISSION,
                state().firstRequest().kind);
    }

    @Test public void clockUpdatesExpiredCalendarStatusWithoutPermissionChange() {
        viewModel.dispatch(OptionsAction.permissionObserved(true, false));
        calendarResult = new CalendarResult.ProviderUnavailable();
        calendarInvalidations.materializeExternalChange();
        assertEquals(CalendarUiState.Status.PROVIDER_UNAVAILABLE, state().calendar.status);

        int before = calendarLoads.get();
        calendarResult = new CalendarResult.Success(Collections.emptyList());
        minuteTick.run();
        assertEquals(CalendarPermissionStatus.GRANTED, state().calendarPermission);
        assertEquals(CalendarUiState.Status.SUCCESS, state().calendar.status);
        minuteTick.run();
        assertEquals(before + 1, calendarLoads.get());
    }

    @Test public void automaticCheckIsRateLimitedAndManualActionBypassesIt() {
        viewModel.dispatch(OptionsAction.resumed());
        viewModel.dispatch(OptionsAction.resumed());
        assertEquals(1, repository.checks.get());
        assertEquals(UpdateUiState.Status.CURRENT, state().update.status);

        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(2, repository.checks.get());
    }

    @Test public void flowNavigationUsesTheRestorableOptionsRequestBoundary() {
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        OptionsRequest request = state().firstRequest();
        assertNotNull(request);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, request.kind);

        viewModel.onCleared();
        savedState.remove("options_request_sequence");
        viewModel = create(savedState);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().firstRequest().kind);

        assertEquals(request.id, "options:" + savedState.get("options_request_sequence"));
        viewModel.dispatch(OptionsAction.acknowledgeRequest(state().firstRequest().id));
        viewModel.dispatch(OptionsAction.openFlowRunsSelected());
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_RUNS, state().firstRequest().kind);
    }

    @Test public void acceptedOfferBecomesStableRestorableInstallRequest() throws Exception {
        repository.available = updateInfo(1_000_201L, "0.2.2", 1024L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        assertNotNull(offer);
        assertEquals(OptionsRequest.Kind.UPDATE_AVAILABLE, offer.kind);

        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        OptionsRequest install = state().firstRequest();
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, install.kind);
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        assertTrue(repository.downloaded);

        String stableId = install.id;
        viewModel.onCleared();
        viewModel = create(savedState);
        assertEquals(stableId, state().firstRequest().id);
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertEquals(UpdateUiState.Status.READY, state().update.status);
    }

    @Test public void installPermissionResultAcknowledgesAndRekeysPendingWork() throws Exception {
        repository.available = updateInfo(5L, "0.2.5", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        String firstInstallId = state().firstRequest().id;

        assertTrue(viewModel.beginInstallSettings(firstInstallId));
        viewModel.dispatch(OptionsAction.installPermissionResult(firstInstallId, true));

        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertNotEquals(firstInstallId, state().firstRequest().id);
        assertSame(state().firstRequest().verified, state().requests.get(0).verified);
    }

    @Test public void failedInstallSettingsLaunchReleasesQueueAndPersistsError() throws Exception {
        repository.available = updateInfo(9L, "0.2.9", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        OptionsRequest install = state().firstRequest();
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, install.kind);

        viewModel.dispatch(OptionsAction.permissionObserved(false, false));
        viewModel.dispatch(OptionsAction.calendarPermissionSelected());
        assertEquals(2, state().requests.size());
        String nextId = state().requests.get(1).id;

        InstallHost ports = new InstallHost();
        OptionsRequestHost host = ports.host(viewModel);
        host.show(install);
        assertNotNull(ports.openSettings.get());
        ports.openSettings.get().run();
        assertEquals(1, ports.settingsLaunches.get());
        assertNull("Failed launch must consume its request without an ActivityResult",
                state().request(install.id));
        assertEquals(nextId, state().firstRequest().id);
        assertEquals(UpdateUiState.Status.ERROR, state().update.status);

        // A late duplicate must neither consume the queued calendar request nor add an error.
        ports.openSettings.get().run();
        assertEquals(1, ports.settingsLaunches.get());
        assertNull(host.pendingInstallSettingsId());
        assertEquals(nextId, state().firstRequest().id);
        assertEquals(2, state().requests.size());
        host.show(state().firstRequest());
        assertEquals(1, ports.calendarLaunches.get());
        OptionsRequest error = state().firstRequest();
        assertEquals(OptionsRequest.Kind.UPDATE_ERROR, error.kind);
        assertEquals(context.getString(R.string.error_update_install), error.message);
        assertEquals(UpdateFailure.Kind.STORAGE, error.errorKind);
        assertEquals(1, state().requests.size());

        viewModel.onCleared();
        viewModel = create(savedState);
        assertNull(state().request(install.id));
        assertEquals(error.id, state().firstRequest().id);
        assertEquals(UpdateUiState.Status.ERROR, state().update.status);
        OptionsRequestHost recreated = ports.host(viewModel);
        recreated.show(state().firstRequest());
        assertNotNull(ports.openReleases.get());
        ports.openReleases.get().run();
        assertEquals(1, ports.releases.get());
        assertEquals(0, ports.installerLaunches.get());
        assertNull(state().firstRequest());

        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(2, repository.checks.get());
        assertEquals(OptionsRequest.Kind.UPDATE_AVAILABLE, state().firstRequest().kind);
    }

    @Test public void successfulSettingsLaunchWaitsForGrantAndStartsInstallerOnce() throws Exception {
        OptionsRequest install = prepareInstall();
        InstallHost ports = new InstallHost();
        ports.settingsStarted = true;
        OptionsRequestHost host = ports.host(viewModel);
        host.show(install);
        ports.openSettings.get().run();
        assertSame(install, state().firstRequest());
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        assertEquals(0, ports.installerLaunches.get());

        // Recreate while the real ActivityResult is still outstanding.
        viewModel.onCleared();
        viewModel = create(savedState);
        assertEquals(install.id, state().firstRequest().id);
        host = ports.host(viewModel);
        assertEquals(install.id, host.pendingInstallSettingsId());
        ports.openSettings.set(null);
        host.show(state().firstRequest());
        assertNull(ports.openSettings.get());
        ports.permissionGranted = true;
        host.installPermissionReturned(install.id);
        OptionsRequest granted = state().firstRequest();
        assertNotEquals(install.id, granted.id);
        ports.permissionGranted = false;
        host.installPermissionReturned(install.id);
        assertSame("A duplicate denial must not consume the rekeyed install", granted,
                state().firstRequest());
        ports.permissionGranted = true;
        host.installPermissionReturned(install.id);
        assertSame("A duplicate grant must not rekey twice", granted, state().firstRequest());
        viewModel.dispatch(OptionsAction.installerFailed(install.id));
        assertSame(granted, state().firstRequest());
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        host.show(granted);
        host.show(state().firstRequest());
        assertNull(state().firstRequest());
        assertEquals(1, ports.installerLaunches.get());
    }

    @Test public void deniedPermissionAndDialogCancellationAllowManualRetry() throws Exception {
        OptionsRequest install = prepareInstall();
        InstallHost ports = new InstallHost();
        ports.settingsStarted = true;
        OptionsRequestHost host = ports.host(viewModel);
        host.show(install);
        ports.openSettings.get().run();
        assertSame(install, state().firstRequest());
        host.installPermissionReturned(install.id);
        assertNull(state().firstRequest());
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest retry = state().firstRequest();
        assertNotEquals(install.id, retry.id);
        host.show(retry);
        ports.dismissSettings.get().run();
        assertNull(state().firstRequest());
        assertEquals(0, ports.installerLaunches.get());
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertEquals(1, repository.downloads.get());
    }

    @Test public void staleSettingsResultCannotConsumeAnotherActiveLaunch() throws Exception {
        OptionsRequest first = prepareInstall();
        InstallHost ports = new InstallHost();
        ports.settingsStarted = true;
        OptionsRequestHost host = ports.host(viewModel);
        host.show(first);
        Runnable openFirst = ports.openSettings.get();
        openFirst.run();
        openFirst.run();
        ports.dismissSettings.get().run();
        assertEquals(1, ports.settingsLaunches.get());
        assertEquals(first.id, host.pendingInstallSettingsId());
        host.installPermissionReturned(first.id);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest second = state().firstRequest();
        assertNotEquals(first.id, second.id);
        host.show(second);
        ports.openSettings.get().run();
        openFirst.run();
        assertEquals(2, ports.settingsLaunches.get());
        host.installPermissionReturned(first.id);
        viewModel.dispatch(OptionsAction.installPermissionResult(first.id, true));
        assertEquals(second.id, host.pendingInstallSettingsId());
        assertSame(second, state().firstRequest());
        host.installPermissionReturned(second.id);
        assertNull(host.pendingInstallSettingsId());
        assertNull(state().firstRequest());
        assertEquals(1, repository.downloads.get());
    }

    @Test public void restoredInstallWithoutLaunchIgnoresUnboundResult() throws Exception {
        OptionsRequest install = prepareInstall();
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        viewModel.dispatch(OptionsAction.installPermissionResult(install.id, false));
        queued.runPending();
        assertEquals(install.id, state().firstRequest().id);
        InstallHost ports = new InstallHost();
        ports.permissionGranted = true;
        OptionsRequestHost host = ports.host(viewModel);
        host.installPermissionReturned(install.id);
        host.show(state().firstRequest());
        assertEquals(1, ports.installerLaunches.get());
        assertNull(state().firstRequest());
    }

    @Test public void failedInstallerLaunchUsesSameConfirmableError() throws Exception {
        OptionsRequest install = prepareInstall();
        InstallHost ports = new InstallHost();
        ports.permissionGranted = true;
        ports.installerStarted = false;
        ports.host(viewModel).show(install);
        assertNull(state().request(install.id));
        OptionsRequest error = state().firstRequest();
        assertEquals(OptionsRequest.Kind.UPDATE_ERROR, error.kind);
        assertEquals(context.getString(R.string.error_update_install), error.message);
        assertEquals(UpdateFailure.Kind.STORAGE, error.errorKind);
        assertEquals(1, ports.installerLaunches.get());
    }

    private OptionsRequest prepareInstall() throws Exception {
        repository.available = updateInfo(9L, "0.2.9", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        return state().firstRequest();
    }

    private static final class InstallHost implements UpdateDialogs, UpdatePlatform {
        final AtomicReference<Runnable> openSettings = new AtomicReference<>();
        final AtomicReference<Runnable> dismissSettings = new AtomicReference<>();
        final AtomicReference<Runnable> openReleases = new AtomicReference<>();
        final AtomicInteger settingsLaunches = new AtomicInteger();
        final AtomicInteger calendarLaunches = new AtomicInteger();
        final AtomicInteger installerLaunches = new AtomicInteger();
        final AtomicInteger releases = new AtomicInteger();
        boolean settingsStarted;
        boolean permissionGranted;
        boolean installerStarted = true;

        OptionsRequestHost host(OptionsViewModel owner) {
            return new OptionsRequestHost(null, owner, this, this, calendarLaunches::incrementAndGet);
        }
        @Override public void showAvailable(UpdateInfo update, Runnable postpone,
                                            Runnable accept, Runnable dismiss) {
            throw new AssertionError("Unexpected update offer");
        }
        @Override public void showInstallPermission(Runnable open, Runnable dismiss) {
            openSettings.set(open);
            dismissSettings.set(dismiss);
        }
        @Override public void showError(String message, Runnable open, Runnable dismiss) {
            assertNotNull(message);
            openReleases.set(open);
        }
        @Override public boolean canInstallPackages() { return permissionGranted; }
        @Override public boolean openInstaller(VerifiedUpdate update) {
            installerLaunches.incrementAndGet();
            return installerStarted;
        }
        @Override public boolean openInstallSettings(String requestId) {
            settingsLaunches.incrementAndGet();
            return settingsStarted;
        }
        @Override public void openReleases() { releases.incrementAndGet(); }
    }

    @Test public void manualFailureIsTypedReportedAndConfirmable() {
        repository.failure = new UpdateFailure(UpdateFailure.Kind.NETWORK, "offline");

        viewModel.dispatch(OptionsAction.manualUpdateSelected());

        assertEquals(UpdateUiState.Status.ERROR, state().update.status);
        assertEquals(UpdateFailure.Kind.NETWORK, state().update.errorKind);
        assertEquals(1, reported.get());
        assertEquals(OptionsRequest.Kind.UPDATE_ERROR, state().firstRequest().kind);
        assertEquals(UpdateFailure.Kind.NETWORK, state().firstRequest().errorKind);
    }

    @Test public void duplicateManualActionCannotStartASecondDownload() throws Exception {
        repository.available = updateInfo(7L, "0.2.7", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));

        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        viewModel.dispatch(OptionsAction.manualUpdateSelected());

        assertEquals(1, repository.downloads.get());
        assertEquals(1, state().requests.size());
    }

    @Test public void staleHostCallbacksCannotRestartOrReplaceWorkflow() throws Exception {
        repository.available = updateInfo(8L, "0.2.8", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        OptionsRequest install = state().firstRequest();

        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        viewModel.dispatch(OptionsAction.installerFailed("options:missing"));

        assertEquals(1, repository.downloads.get());
        assertSame(install, state().firstRequest());
        assertEquals(UpdateUiState.Status.READY, state().update.status);
    }

    @Test public void dueResumeDoesNotConsumeOfferBehindOtherHostWork() throws Exception {
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        repository.available = updateInfo(9L, "0.2.9", 1L);
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        queued.runPending();
        OptionsRequest offer = state().requests.get(1);
        assertEquals(OptionsRequest.Kind.UPDATE_AVAILABLE, offer.kind);
        viewModel.dispatch(OptionsAction.resumed());
        assertEquals("a declined automatic check must not mark the interval",
                0L, updatePreferences.lastCheck);
        viewModel.dispatch(OptionsAction.acknowledgeRequest(state().firstRequest().id));
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        assertEquals(UpdateUiState.Status.DOWNLOADING, state().update.status);
        queued.runPending();
        assertEquals(1, repository.downloads.get());
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
    }

    @Test public void sameVersionDifferentContractCannotConsumeOffer() throws Exception {
        repository.available = updateInfo(9L, "0.2.9", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id,
                updateInfo(9L, "different", 1L)));
        assertSame(offer, state().firstRequest());
        assertEquals(0, repository.downloads.get());
    }

    @Test public void restoredInstallIsNotPublishedUntilWorkerRevalidates() throws Exception {
        OptionsRequest install = prepareInstall();
        String id = install.id;
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        assertNull("unverified restore must not reach host", state().request(id));
        assertEquals(UpdateUiState.Status.CHECKING, state().update.status);
        queued.runPending();
        assertEquals(id, state().firstRequest().id);
        assertEquals(UpdateUiState.Status.READY, state().update.status);
    }

    @Test public void restoredInstallKeepsIdentityAndQueueWhenRepositoryReturnsBoundPath()
            throws Exception {
        OptionsRequest original = prepareInstall();
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        File adopted = new File(context.getCacheDir(), "options-test-bound-update.apk");
        assertTrue(adopted.isFile() || adopted.createNewFile());
        repository.restoreResultFile = adopted;
        viewModel.onCleared();
        QueuedUpdateExecutor first = new QueuedUpdateExecutor();
        viewModel = create(savedState, first);
        assertNull(state().firstRequest());
        first.runPending();
        assertEquals(original.id, state().firstRequest().id);
        assertEquals(adopted, state().firstRequest().verified.apk);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().requests.get(1).kind);
        assertEquals(original.verified.apk, repository.lastRestoredPath);

        // The next owner reads the now-bound path from the existing checkpoint.
        repository.restoreResultFile = null;
        viewModel.onCleared();
        QueuedUpdateExecutor second = new QueuedUpdateExecutor();
        viewModel = create(savedState, second);
        assertNull(state().firstRequest());
        second.runPending();
        assertEquals(original.id, state().firstRequest().id);
        assertEquals(adopted, repository.lastRestoredPath);
        assertEquals(adopted, state().firstRequest().verified.apk);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().requests.get(1).kind);
        assertEquals(2, repository.revalidations);
    }

    @Test public void pendingRestoreSurvivesSecondRecreationAndHoldsLaterHostWork()
            throws Exception {
        OptionsRequest install = prepareInstall();
        String id = install.id;
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        viewModel.onCleared();
        QueuedUpdateExecutor first = new QueuedUpdateExecutor();
        viewModel = create(savedState, first);
        assertNull(state().firstRequest());
        viewModel.dispatch(OptionsAction.openFlowRunsSelected());
        viewModel.dispatch(OptionsAction.resumed());
        assertEquals(0L, updatePreferences.lastCheck);
        viewModel.onCleared();

        QueuedUpdateExecutor second = new QueuedUpdateExecutor();
        viewModel = create(savedState, second);
        first.runPending();
        assertNull(state().firstRequest());
        second.runPending();
        assertEquals(id, state().firstRequest().id);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().requests.get(1).kind);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_RUNS, state().requests.get(2).kind);
        assertEquals(UpdateUiState.Status.READY, state().update.status);
    }

    @Test public void failedRestoreReleasesQueueWithoutInstallerWork() throws Exception {
        OptionsRequest install = prepareInstall();
        assertTrue(viewModel.beginInstallSettings(install.id));
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        repository.restoreFailure = new UpdateFailure(UpdateFailure.Kind.CHECKSUM_MISMATCH,
                "tampered restored file");
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        assertNull(state().firstRequest());
        queued.runPending();
        assertEquals(UpdateUiState.Status.ERROR, state().update.status);
        assertEquals(UpdateFailure.Kind.CHECKSUM_MISMATCH, state().update.errorKind);
        assertNull(viewModel.pendingInstallSettingsId());
        viewModel.dispatch(OptionsAction.installPermissionResult(install.id, true));
        assertEquals(install.id, state().firstRequest().id);
        assertEquals(OptionsRequest.Kind.UPDATE_ERROR, state().firstRequest().kind);
        assertNull(state().firstRequest().verified);
        viewModel.dispatch(OptionsAction.acknowledgeRequest(install.id));
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().firstRequest().kind);
    }

    @Test public void failedRestoreAllowsFreshCheckAndManualDownload() throws Exception {
        OptionsRequest previous = prepareInstall();
        repository.restoreFailure = new UpdateFailure(UpdateFailure.Kind.CHECKSUM_MISMATCH,
                "tampered restored file");
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        queued.runPending();
        assertEquals(OptionsRequest.Kind.UPDATE_ERROR, state().firstRequest().kind);
        viewModel.dispatch(OptionsAction.acknowledgeRequest(previous.id));

        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        queued.runPending();
        OptionsRequest offer = state().firstRequest();
        assertEquals(OptionsRequest.Kind.UPDATE_AVAILABLE, offer.kind);
        assertTrue(previous.update.sameRelease(offer.update));
        viewModel.dispatch(OptionsAction.updateAccepted(offer.id, offer.update));
        queued.runPending();
        assertEquals(2, repository.downloads.get());
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertNotEquals(previous.id, state().firstRequest().id);
    }

    @Test public void deniedPermissionSurvivesProcessLossDuringRestore() throws Exception {
        OptionsRequest install = restoreTwiceWithPermissionResult(false);
        assertNull(state().firstRequest());

        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertNotEquals(install.id, state().firstRequest().id);
        assertEquals(1, repository.downloads.get());
    }

    @Test public void grantedPermissionSurvivesProcessLossAndRekeysBehindQueuedWork() throws Exception {
        OptionsRequest install = restoreTwiceWithPermissionResult(true);
        assertEquals(1, state().requests.size());
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertNotEquals(install.id, state().firstRequest().id);
    }

    private OptionsRequest restoreTwiceWithPermissionResult(boolean granted) throws Exception {
        OptionsRequest install = prepareInstall();
        assertTrue(viewModel.beginInstallSettings(install.id));
        viewModel.dispatch(OptionsAction.openFlowSetupSelected());
        viewModel.onCleared();
        QueuedUpdateExecutor first = new QueuedUpdateExecutor();
        viewModel = create(savedState, first);
        viewModel.dispatch(OptionsAction.installPermissionResult(install.id, granted));
        assertNull(state().firstRequest());
        viewModel.onCleared();

        QueuedUpdateExecutor second = new QueuedUpdateExecutor();
        viewModel = create(savedState, second);
        first.runPending();
        assertNull(state().firstRequest());
        second.runPending();
        assertEquals(UpdateUiState.Status.READY, state().update.status);
        assertEquals(OptionsRequest.Kind.OPEN_FLOW_SETUP, state().firstRequest().kind);
        viewModel.dispatch(OptionsAction.acknowledgeRequest(state().firstRequest().id));
        return install;
    }

    @Test public void permissionResultBeforeRestoreVerifiesCandidateAndRekeysOnce()
            throws Exception {
        OptionsRequest install = prepareInstall();
        assertTrue(viewModel.beginInstallSettings(install.id));
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(savedState, queued);
        viewModel.dispatch(OptionsAction.installPermissionResult(install.id, true));
        assertNull(state().firstRequest());
        queued.runPending();
        assertNotEquals(install.id, state().firstRequest().id);
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
        assertEquals(1, repository.revalidations);
        InstallHost host = new InstallHost();
        host.permissionGranted = true;
        host.installerStarted = true;
        host.host(viewModel).show(state().firstRequest());
        assertEquals(1, host.installerLaunches.get());
        assertNull(state().firstRequest());
    }

    @Test public void manualDownloadConsumesMatchingOfferAndPostponeDoesNotMarkCheck()
            throws Exception {
        repository.available = updateInfo(9L, "0.2.9", 1L);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        OptionsRequest offer = state().firstRequest();
        viewModel.dispatch(OptionsAction.updatePostponed(offer.id, offer.update));
        assertNull(state().firstRequest());
        assertEquals(0L, updatePreferences.lastCheck);
        viewModel.dispatch(OptionsAction.resumed());
        assertEquals(now.get(), updatePreferences.lastCheck);
        assertNull(state().firstRequest()); // automatic prompt is postponed
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(1, repository.downloads.get());
        assertEquals(OptionsRequest.Kind.INSTALL_UPDATE, state().firstRequest().kind);
    }

    @Test public void clearedOwnerRejectsLateUpdateResultWithoutAbortingStartedWork() {
        viewModel.onCleared();
        QueuedUpdateExecutor queued = new QueuedUpdateExecutor();
        viewModel = create(new SavedStateHandle(), queued);
        viewModel.dispatch(OptionsAction.manualUpdateSelected());
        assertEquals(UpdateUiState.Status.CHECKING, state().update.status);

        viewModel.onCleared();
        queued.runPending();

        assertTrue(queued.closed);
        assertTrue(queued.ran);
        assertEquals(UpdateUiState.Status.CHECKING, state().update.status);
        assertNull(state().firstRequest());
    }

    private OptionsViewModel create(SavedStateHandle handle) {
        return create(handle, new DirectUpdateExecutor());
    }

    private OptionsViewModel create(SavedStateHandle handle, UpdateExecutor updateExecutor) {
        CalendarDataSource calendar = new CalendarDataSource() {
            @Override public CalendarResult loadToday() {
                calendarLoads.incrementAndGet();
                return calendarResult;
            }
            @Override public Subscription observeChanges(Runnable observer) {
                return () -> { };
            }
        };
        if (invalidations != null) invalidations.close();
        calendarInvalidations = new CalendarInvalidationSource(calendar);
        invalidations = new PresentationInvalidationSource(new DatabaseInvalidationSource(database),
                calendarInvalidations, new PreferenceInvalidationSource(uiPreferences),
                TestClockSignals.utc(new FixedClock(), observer -> {
                    minuteTick = observer;
                    return () -> { };
                }),
                Runnable::run);
        return new OptionsViewModel(uiPreferences, calendar, new FixedClock(), new NoOpLogger(),
                (resource, arguments) -> resource == R.string.error_update_download
                        ? "download failed" : resource == R.string.error_update_install
                        ? context.getString(resource) : "check failed",
                repository, updatePreferences, failure -> reported.incrementAndGet(), now::get,
                true, calendarInvalidations::materializeExternalChange, handle,
                new DirectExecutorService(), updateExecutor, invalidations,
                Runnable::run);
    }

    private OptionsScreenState state() { return viewModel.state().getValue(); }

    private static UpdateInfo updateInfo(long version, String name, long size)
            throws UpdateFailure {
        ReleaseMetadata metadata = ReleaseMetadata.create(version, name,
                "de.thonktank.autosecretary", "AutoSecretary.apk", size,
                repeat('a', 64), repeat('b', 64), repeat('c', 40));
        return UpdateInfo.from(metadata, "https://github.com/AutoSecretary.apk");
    }

    private static String repeat(char value, int count) {
        return String.join("", Collections.nCopies(count, String.valueOf(value)));
    }

    private static final class FakeRepository implements UpdateRepository {
        final Context context;
        final AtomicInteger checks = new AtomicInteger();
        final AtomicInteger downloads = new AtomicInteger();
        UpdateInfo available;
        UpdateFailure failure;
        boolean downloaded;
        int revalidations;
        UpdateFailure restoreFailure;
        File restoreResultFile;
        File lastRestoredPath;

        FakeRepository(Context context) { this.context = context; }

        @Override public UpdateCheckResult check() throws UpdateFailure {
            checks.incrementAndGet();
            if (failure != null) throw failure;
            return available == null ? UpdateCheckResult.current()
                    : UpdateCheckResult.available(available);
        }

        @Override public VerifiedUpdate revalidate(UpdateInfo update, File apk)
                throws UpdateFailure {
            revalidations++;
            lastRestoredPath = apk;
            if (restoreFailure != null) throw restoreFailure;
            return VerifiedUpdate.fromVerifiedFile(update,
                    restoreResultFile == null ? apk : restoreResultFile);
        }

        @Override public VerifiedUpdate download(UpdateInfo update, IntConsumer progress)
                throws UpdateFailure {
            downloads.incrementAndGet();
            downloaded = true;
            progress.accept(50);
            File apk = new File(context.getCacheDir(), "options-test-update.apk");
            try {
                if (!apk.exists() && !apk.createNewFile()) throw new IOException("create failed");
            } catch (IOException error) {
                throw new UpdateFailure(UpdateFailure.Kind.STORAGE, "create failed", error);
            }
            return VerifiedUpdate.fromVerifiedFile(update, apk);
        }
    }

    private static final class FakeUpdatePreferences implements UpdatePreferences {
        long lastCheck;
        long postponedCode = -1L;
        long postponedAt;
        @Override public boolean shouldCheckUpdates(long nowMillis) {
            return lastCheck <= 0L || nowMillis < lastCheck
                    || nowMillis - lastCheck >= 24L * 60L * 60L * 1000L;
        }
        @Override public void markUpdateCheck(long nowMillis) { lastCheck = nowMillis; }
        @Override public boolean shouldPromptForUpdate(long versionCode, long nowMillis) {
            return postponedCode != versionCode || nowMillis < postponedAt
                    || nowMillis - postponedAt >= 24L * 60L * 60L * 1000L;
        }
        @Override public void postponeUpdate(long versionCode, long nowMillis) {
            postponedCode = versionCode;
            postponedAt = nowMillis;
        }
    }

    private static final class DirectUpdateExecutor implements UpdateExecutor {
        @Override public void execute(Runnable task) { task.run(); }
        @Override public void close() { }
    }

    private static final class QueuedUpdateExecutor implements UpdateExecutor {
        private final AtomicReference<Runnable> pending = new AtomicReference<>();
        boolean closed;
        boolean ran;
        @Override public void execute(Runnable task) {
            if (!pending.compareAndSet(null, task)) throw new IllegalStateException("already queued");
        }
        @Override public void close() { closed = true; }
        void runPending() {
            Runnable task = pending.getAndSet(null);
            if (task != null) {
                ran = true;
                task.run();
            }
        }
    }

    private static final class DirectExecutorService extends AbstractExecutorService {
        private boolean shutdown;
        @Override public void shutdown() { shutdown = true; }
        @Override public List<Runnable> shutdownNow() {
            shutdown = true;
            return Collections.emptyList();
        }
        @Override public boolean isShutdown() { return shutdown; }
        @Override public boolean isTerminated() { return shutdown; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) {
            return shutdown;
        }
        @Override public void execute(Runnable command) {
            if (shutdown) throw new IllegalStateException("shut down");
            command.run();
        }
    }

    private static final class FixedClock implements Clock {
        @Override public LocalDate today() { return LocalDate.of(2026, 8, 25); }
        @Override public LocalTime time() { return LocalTime.NOON; }
    }

    private static final class NoOpLogger implements AppLogger {
        @Override public void info(String tag, String message) { }
        @Override public void error(String tag, String message, Throwable error) { }
    }
}
