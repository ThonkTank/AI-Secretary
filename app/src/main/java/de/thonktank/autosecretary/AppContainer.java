package de.thonktank.autosecretary;


import android.content.Context;
import java.util.concurrent.Executors;
import de.thonktank.autosecretary.presentation.secretary.SecretaryConversation;

import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.data.local.DatabaseFactory;
import de.thonktank.autosecretary.data.observable.AndroidMinuteTicker;
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource;
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource;
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource;
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.UuidGenerator;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.shell.AppAppearance;
import de.thonktank.autosecretary.presentation.DashboardTexts;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.update.application.UpdateRepository;
import de.thonktank.autosecretary.update.application.UpdateClock;
import de.thonktank.autosecretary.update.application.UpdateConfiguration;
import de.thonktank.autosecretary.update.application.UpdateExecutorFactory;
import de.thonktank.autosecretary.update.application.UpdatePreferences;
import de.thonktank.autosecretary.update.infrastructure.DisabledUpdateRepository;
import de.thonktank.autosecretary.update.infrastructure.GitHubUpdateRepository;
import de.thonktank.autosecretary.update.infrastructure.SerialUpdateExecutor;
import de.thonktank.autosecretary.update.infrastructure.SharedUpdatePreferences;
import de.thonktank.autosecretary.update.infrastructure.UpdateInstaller;
import de.thonktank.autosecretary.update.infrastructure.UrlConnectionHttpTransport;
import de.thonktank.autosecretary.update.domain.UpdateTrustPolicy;
import de.thonktank.autosecretary.timer.AndroidTimerClock;
import de.thonktank.autosecretary.timer.AndroidTimerScheduler;
import de.thonktank.autosecretary.timer.RoomTimerSessionStore;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerNotificationPublisher;
import de.thonktank.autosecretary.agent.BundledAssistant;
import de.thonktank.autosecretary.agent.AgentConversationStore;
import de.thonktank.autosecretary.agent.AgentInference;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.agent.RoomAgentConversationStore;

public final class AppContainer {
    public final AppDatabase database;
    public final DatabaseInvalidationSource databaseInvalidations;
    public final Clock clock;
    final MomentSource moments;
    public final ZoneIdProvider zones;
    public final IdGenerator ids;
    public final AppLogger logger;
    public final CatalogUseCases catalog;
    public final TodayUseCases today;
    public final FlowUseCases flows;
    public final CalendarDataSource calendar;
    public final UiPreferences uiPreferences;
    public final CalendarInvalidationSource calendarInvalidations;
    public final PreferenceInvalidationSource preferenceInvalidations;
    public final ClockInvalidationSource clockInvalidations;
    public final PresentationInvalidationSource presentationInvalidations;
    public final AppAppearance appearance;
    public final DashboardPresenter dashboardPresenter;
    public final CurrentDayPreparation currentDay;
    public final UiTextProvider texts;
    public final AppExecutors executors;
    public final WidgetUpdateCoordinator widgetUpdates;
    public final FlowWakeScheduler flowWakeScheduler;
    public final UpdateConfiguration updateConfiguration;
    public final UpdateRepository updates;
    public final UpdatePreferences updatePreferences;
    public final UpdateClock updateClock;
    public final UpdateExecutorFactory updateExecutors;
    public final UpdateInstaller updateInstaller;
    public final TimerManager timers;
    private final AgentConversationStore agentConversation;
    public final AgentInference agentInference;
    private SecretaryConversation secretary;

    public AppContainer(Context context, Clock clock, ZoneIdProvider zones,
                        IdGenerator ids, AppLogger logger, DatabaseFactory databases) {
        this(context, clock, zones, ids, logger, databases, new SystemMomentSource());
    }

    AppContainer(Context context, Clock clock, ZoneIdProvider zones,
                 IdGenerator ids, AppLogger logger, DatabaseFactory databases, MomentSource moments) {
        Context app = context.getApplicationContext();
        this.clock = clock;
        this.moments = moments;
        this.zones = zones;
        this.ids = ids;
        this.logger = logger;
        this.database = databases.create(app);
        this.databaseInvalidations = new DatabaseInvalidationSource(database);
        this.uiPreferences = new UiPreferences(app, logger);
        this.executors = new AppExecutors();
        this.timers = new TimerManager(new RoomTimerSessionStore(database),
                new AndroidTimerScheduler(app), new TimerNotificationPublisher(app),
                new AndroidTimerClock(app), executors.timerSerial, logger);
        ApplicationUseCaseComposition useCases = new ApplicationUseCaseComposition(database,
                clock, moments, ids, uiPreferences, timers, uiPreferences::restTimerDefaultSeconds);
        this.catalog = useCases.catalog;
        this.today = useCases.today;
        this.flows = useCases.flows;
        this.texts = new AndroidUiTextProvider(app);
        this.calendar = new CalendarRepository(app, clock, zones,
                uiPreferences::calendarPolicy, logger, texts);
        this.calendarInvalidations = new CalendarInvalidationSource(calendar);
        this.preferenceInvalidations = new PreferenceInvalidationSource(uiPreferences);
        this.clockInvalidations = new ClockInvalidationSource(
                moments, zones, new AndroidMinuteTicker());
        this.presentationInvalidations = new PresentationInvalidationSource(databaseInvalidations,
                calendarInvalidations, preferenceInvalidations, clockInvalidations);
        this.appearance = new AppAppearance(uiPreferences, clockInvalidations, presentationInvalidations);
        this.flowWakeScheduler = new FlowWakeScheduler(app, flows.activateReadyFlows, logger);
        this.currentDay = useCases.currentDay(flowWakeScheduler::reschedule);
        this.dashboardPresenter = new DashboardPresenter(clock, today.loadDashboard,
                DashboardTexts.projection(texts), currentDay);
        this.widgetUpdates = WidgetUpdateCoordinator.create(app, this, executors.widgetSerial);
        this.updateConfiguration = BuildConfig.DEBUG
                ? UpdateConfiguration.development(BuildConfig.UPDATE_REPOSITORY_OWNER,
                        BuildConfig.UPDATE_REPOSITORY_NAME, BuildConfig.UPDATE_METADATA_ASSET,
                        BuildConfig.UPDATE_APK_ASSET, BuildConfig.UPDATE_TAG_PREFIX)
                : UpdateConfiguration.production(BuildConfig.UPDATE_REPOSITORY_OWNER,
                        BuildConfig.UPDATE_REPOSITORY_NAME, BuildConfig.UPDATE_METADATA_ASSET,
                        BuildConfig.UPDATE_APK_ASSET, BuildConfig.UPDATE_TAG_PREFIX);
        this.updatePreferences = new SharedUpdatePreferences(app);
        this.updateClock = System::currentTimeMillis;
        this.updateExecutors = SerialUpdateExecutor::new;
        UpdateTrustPolicy updateTrust = UpdateTrustPolicy.github();
        this.updates = updateConfiguration.remoteChecksEnabled
                ? new GitHubUpdateRepository(app, updateConfiguration.repositoryOwner,
                        updateConfiguration.repositoryName, updateConfiguration.metadataAsset,
                        updateConfiguration.apkAsset, updateConfiguration.tagPrefix,
                        new UrlConnectionHttpTransport(updateTrust), updateTrust)
                : new DisabledUpdateRepository();
        this.updateInstaller = new UpdateInstaller();
        this.agentConversation = new RoomAgentConversationStore(database, useCases.transactions);
        this.agentInference = new BundledAssistant(app, new de.thonktank.autosecretary.agent.RoomAssistantTaskLookup(
                database.catalog(), catalog.loadAgentTaskCatalog), clock);
    }

    public synchronized SecretaryConversation secretary() {
        if (secretary == null) {
            secretary = new SecretaryConversation(agentConversation, catalog, currentDay,
                    agentInference, new AgentJsonCodec(), ids, logger,
                    Executors.newSingleThreadExecutor(job -> new Thread(job, "auto-secretary-chat")));
        }
        return secretary;
    }

    public static AppContainer create(Context context, AppLogger logger) {
        ZoneIdProvider zones = new SystemZoneIdProvider();
        return new AppContainer(context, new SystemClock(zones), zones,
                new UuidGenerator(), logger, new DatabaseFactory());
    }
}
