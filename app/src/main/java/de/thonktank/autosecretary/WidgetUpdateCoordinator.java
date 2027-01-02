package de.thonktank.autosecretary;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.observable.DayRefresh;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.widget.WidgetPresenter;
import de.thonktank.autosecretary.widget.WidgetUiModel;
import kotlinx.coroutines.flow.Flow;

/** Owns the single observable read pipeline for every installed RemoteViews widget. */
public final class WidgetUpdateCoordinator {
    interface LatestCycleLoader {
        WidgetPresenter.CycleData load(DayRefresh refresh);
    }
    interface Projector {
        WidgetUiModel present(WidgetPresenter.CycleData data, WidgetSizeClassifier.Size size);
    }
    interface ViewsFactory { RemoteViews create(WidgetUiModel model); }
    interface InstalledHost {
        int[] installedIds();
        Bundle options(int widgetId);
        void update(int widgetId, RemoteViews views);
        void clearCalendar(int widgetId, WidgetSizeClassifier.Size size);
    }
    interface Invalidations {
        Flow<PresentationInvalidation> changes();
        void materializeHostChange();
    }

    private final Object lifecycleLock = new Object();
    private final Executor executor;
    private final AppLogger logger;
    private final WidgetSizeClassifier sizes;
    private final Consumer<DayRefresh> preparation;
    private final LatestCycleLoader latestLoader;
    private final Projector projector;
    private final ViewsFactory viewsFactory;
    private final InstalledHost installedHost;
    private final Invalidations invalidations;
    private final Executor collectionExecutor;
    private Observation observation;

    WidgetUpdateCoordinator(Executor executor, AppLogger logger, WidgetSizeClassifier sizes,
                            Consumer<DayRefresh> preparation,
                            LatestCycleLoader latestLoader, Projector projector,
                            ViewsFactory viewsFactory, InstalledHost installedHost,
                            Invalidations invalidations) {
        this(executor, logger, sizes, preparation, latestLoader, projector, viewsFactory,
                installedHost, invalidations, null);
    }

    WidgetUpdateCoordinator(Executor executor, AppLogger logger, WidgetSizeClassifier sizes,
                            Consumer<DayRefresh> preparation,
                            LatestCycleLoader latestLoader, Projector projector,
                            ViewsFactory viewsFactory, InstalledHost installedHost,
                            Invalidations invalidations, Executor collectionExecutor) {
        this.executor = executor;
        this.logger = logger;
        this.sizes = sizes;
        this.preparation = preparation;
        this.latestLoader = latestLoader;
        this.projector = projector;
        this.viewsFactory = viewsFactory;
        this.installedHost = installedHost;
        this.invalidations = invalidations;
        this.collectionExecutor = collectionExecutor;
    }

    static WidgetUpdateCoordinator create(Context context, AppContainer container,
                                          Executor executor) {
        Context app = context.getApplicationContext();
        WidgetPresenter presenter = new WidgetPresenter(app, container);
        WidgetRemoteViewsFactory factory = new WidgetRemoteViewsFactory(app,
                new WidgetForestCache());
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        InstalledHost host = new InstalledHost() {
            @Override public int[] installedIds() {
                return manager.getAppWidgetIds(new ComponentName(app, TaskWidgetProvider.class));
            }
            @Override public Bundle options(int widgetId) {
                return manager.getAppWidgetOptions(widgetId);
            }
            @Override public void update(int widgetId, RemoteViews views) {
                manager.updateAppWidget(widgetId, views);
            }
            @Override public void clearCalendar(int widgetId, WidgetSizeClassifier.Size size) {
                manager.partiallyUpdateAppWidget(widgetId, factory.clearCalendar(size));
            }
        };
        PresentationInvalidationSource source = container.presentationInvalidations;
        Invalidations invalidations = new Invalidations() {
            @Override public Flow<PresentationInvalidation> changes() {
                return source.getWidgetChanges();
            }
            @Override public void materializeHostChange() {
                source.materializeWidgetHostChange();
            }
        };
        return new WidgetUpdateCoordinator(executor, container.logger,
                new WidgetSizeClassifier(), presenter::prepare, presenter::load,
                presenter::present, factory::create, host, invalidations);
    }

    public void update(AppWidgetManager manager, int[] widgetIds, Runnable completion) {
        if (widgetIds == null || widgetIds.length == 0) {
            complete(completion);
            reconcileInstalledWidgets();
            return;
        }
        requestObservableUpdate(completion);
    }

    public void updateOne(AppWidgetManager manager, int widgetId, Bundle options,
                          Runnable completion) {
        requestObservableUpdate(completion);
    }

    /** Starts observation only when the launcher currently owns at least one widget. */
    public void reconcileInstalledWidgets() {
        int[] ids;
        try {
            ids = installedHost.installedIds();
        } catch (RuntimeException error) {
            logger.error("WidgetUpdate", "Could not inspect installed widgets", error);
            return;
        }
        if (ids == null || ids.length == 0) {
            stopObserving();
            return;
        }
        try {
            synchronized (lifecycleLock) {
                if (observation == null) observation = new Observation();
            }
        } catch (RuntimeException error) {
            logger.error("WidgetUpdate", "Could not start widget observation", error);
        }
    }

    /** Stops source collection when the provider reports that its final widget was removed. */
    public void stopObserving() {
        Observation active;
        List<Runnable> completions;
        synchronized (lifecycleLock) {
            active = observation;
            if (active == null) return;
            observation = null;
            completions = new ArrayList<>(active.pending);
            active.pending.clear();
        }
        active.reads.close();
        completeAll(completions);
    }

    boolean observingForTest() {
        synchronized (lifecycleLock) { return observation != null; }
    }

    private void requestObservableUpdate(Runnable completion) {
        try {
            synchronized (lifecycleLock) {
                if (observation == null) {
                    // The initial read already covers the first provider request.
                    observation = new Observation();
                } else {
                    invalidations.materializeHostChange();
                }
                observation.pending.add(completion);
            }
        } catch (RuntimeException error) {
            logger.error("WidgetUpdate", "Could not request widget update", error);
            complete(completion);
        }
    }

    /** collectLatest serializes cycles. A superseded read leaves its requests for its successor. */
    private final class Observation {
        final List<Runnable> pending = new ArrayList<>();
        final LatestReadPipeline<DayRefresh, WidgetPresenter.CycleData> reads;
        private int preparedCount;

        Observation() {
            reads = DayRefresh.observe(invalidations.changes(), DayRefresh::widget, executor,
                    collectionExecutor, this::prepare, latestLoader::load, this::publish, this::readFailed);
        }

        private void prepare(DayRefresh event) {
            synchronized (lifecycleLock) {
                preparedCount = pending.size();
            }
            clearCalendarLeaves();
            preparation.accept(event);
        }

        private void clearCalendarLeaves() {
            try {
                int[] ids = installedHost.installedIds();
                if (ids == null) return;
                for (int widgetId : ids) {
                    WidgetSizeClassifier.Size size = sizes.classify(installedHost.options(widgetId));
                    if (size == WidgetSizeClassifier.Size.TALL || size == WidgetSizeClassifier.Size.LARGE)
                        installedHost.clearCalendar(widgetId, size);
                }
            } catch (RuntimeException error) {
                logger.error("WidgetUpdate", "Could not clear pending widget calendar", error);
            }
        }

        private void publish(WidgetPresenter.CycleData data) {
            boolean empty = false;
            try {
                int[] ids = installedHost.installedIds();
                empty = ids == null || ids.length == 0;
                if (!empty) render(data, ids);
            } catch (RuntimeException error) {
                logger.error("WidgetUpdate", "Could not publish widget data", error);
            } finally {
                finish(empty);
            }
        }

        private void readFailed(Throwable error) {
            logger.error("WidgetUpdate", "Could not load widget data", error);
            finish(false);
        }

        private void finish(boolean empty) {
            List<Runnable> completions;
            boolean stop;
            synchronized (lifecycleLock) {
                if (observation != this) return;
                // A resize arriving during rendering needs the next projection.
                List<Runnable> prepared = pending.subList(0, preparedCount);
                completions = new ArrayList<>(prepared);
                prepared.clear();
                stop = empty && pending.isEmpty();
                if (stop) observation = null;
            }
            if (stop) reads.close();
            completeAll(completions);
        }
    }

    private void render(WidgetPresenter.CycleData data, int[] widgetIds) {
        for (int widgetId : widgetIds) {
            try {
                WidgetSizeClassifier.Size size = sizes.classify(installedHost.options(widgetId));
                installedHost.update(widgetId, viewsFactory.create(projector.present(data, size)));
            } catch (RuntimeException error) {
                logger.error("WidgetUpdate", "Could not update widget " + widgetId, error);
            }
        }
    }

    private void completeAll(List<Runnable> completions) {
        for (Runnable completion : completions) complete(completion);
    }

    private void complete(Runnable completion) {
        if (completion == null) return;
        try {
            completion.run();
        } catch (RuntimeException error) {
            logger.error("WidgetUpdate", "Could not finish widget update", error);
        }
    }
}
