package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner;
import java.util.function.BiConsumer;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeHostView;
import de.thonktank.autosecretary.presentation.options.OptionsActionSink;
import de.thonktank.autosecretary.presentation.options.OptionsAction;
import de.thonktank.autosecretary.presentation.options.OptionsScreenState;
import de.thonktank.autosecretary.presentation.shell.AppShellScreenState;
import de.thonktank.autosecretary.presentation.secretary.SecretaryComposeHostView;
import de.thonktank.autosecretary.ui.today.FocusCardUiModel;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.presentation.today.TodayComposeHostView;
import de.thonktank.autosecretary.ui.today.*;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;


import java.util.ArrayList;
import java.util.List;

public final class DashboardRenderer {
    private final Context context;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final UiStyle style;
    private final TodayActionSink todayActions;
    private final OptionsActionSink optionsActions;
    private final String version;
    private final RewardAnchorRegistry rewardAnchors;
    private final TaskManagementActionSink taskManagementActions;
    private final BiConsumer<TaskListFilter, Boolean> listActions;
    private NavigationDestination mounted;
    private TaskListControls listControls;
    private View listRule;
    private java.util.function.Consumer<NavigationDestination> navigate;
    private SecretaryComposeHostView assistant;

    public void setNavigate(java.util.function.Consumer<NavigationDestination> navigate) {
        this.navigate = navigate;
    }

    private final EdgeAutoScroller.ScrollHost scrollHost;
    private TodayOverviewView overview;
    private TodayComposeHostView composeToday;
    private boolean previewRequested;
    private boolean composeMounted;
    private TodayDetailControls detailControls;
    private String selectedKey;
    private TodayUiModel boundDashboard;
    private TaskListCatalog boundCatalog;
    private DayPalette boundPalette;
    private Boolean boundOrder;
    private final java.util.EnumMap<NavigationDestination, TodayOverviewView.ScrollPosition> listPositions =
            new java.util.EnumMap<>(NavigationDestination.class);
    private CompletedTodayView completedToday;
    private TaskManagementComposeHostView taskManagement;
    private OptionsView options;

    public DashboardRenderer(Context context, ScrollView scroll, LinearLayout content,
                             TodayActionSink todayActions,
                             OptionsActionSink optionsActions,
                             String version,
                             RewardAnchorRegistry rewardAnchors,
                             TaskManagementActionSink taskManagementActions,
                             BiConsumer<TaskListFilter, Boolean> listActions) {
        this.context = context;
        this.scroll = scroll;
        scrollHost = new EdgeAutoScroller.AndroidScrollHost(scroll);
        this.content = content;
        this.todayActions = todayActions;
        this.optionsActions = optionsActions;
        this.version = version;
        this.rewardAnchors = rewardAnchors;
        this.taskManagementActions = taskManagementActions;
        this.listActions = listActions;
        style = new UiStyle(context);
    }

    /** Temporary opt-in on the isolated instrumentation package only. No user-data release path. */
    public void enableComposeTodayPreview() {
        if (!BuildConfig.DEBUG || !"de.thonktank.autosecretary.test".equals(context.getPackageName()))
            throw new IllegalStateException("Today Compose preview requires the isolated test app");
        previewRequested = true;
    }

    public void render(AppShellScreenState shell, TodayScreenState todayState,
                       de.thonktank.autosecretary.presentation.management.TaskManagementScreenState managementState,
                       OptionsScreenState optionsState) {
        TaskManagementUiState taskManagementState = managementState == null ? null : managementState.content;
        boolean all = shell.navigation == NavigationDestination.ALL_TASKS;
        boolean useCompose = previewRequested && shell.navigation.isTaskList()
                && TodayComposeHostView.supports(todayState, all);
        if (mounted != shell.navigation || composeMounted != useCompose) mount(shell.navigation, useCompose);
        if (shell.navigation.isTaskList()) {
            TaskListCatalog catalog = taskManagementState == null ? TaskListCatalog.empty() : taskManagementState.listCatalog;
            Boolean order = taskManagementState == null ? null : taskManagementState.presentation.priorityOrder;
            if (composeMounted) {
                selectedKey = todayState.today().focus == null ? null
                        : todayState.today().focus.actionTarget.item.key();
                composeToday.bind(todayState, shell.palette, catalog, order, all, todayActions,
                        taskManagementActions, listActions, navigate, rewardAnchors,
                        managementState != null && managementState.catalogLoading);
            } else bindToday(todayState, shell.palette, catalog, order);
        }
        else if (shell.navigation == NavigationDestination.MANAGEMENT)
            taskManagement.bind(taskManagementState, shell.palette, taskManagementActions,
                    todayState.today().flowRuns, shell.nowEpochMillis,
                    () -> optionsActions.emit(OptionsAction.openFlowRunsSelected()));
        else if (shell.navigation == NavigationDestination.OPTIONS) options.bind(optionsState, version);
    }

    public void animateEditorTransition(Runnable finished) {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            trace("editor-settled", "animations=false");
            finished.run();
            return;
        }
        List<View> leaves = new ArrayList<>();
        if (composeMounted && composeToday != null && composeToday.isShown()) leaves.add(composeToday);
        else if (overview != null && overview.isShown()) leaves.add(overview);
        if (leaves.isEmpty()) {
            trace("editor-settled", "leaves=0");
            finished.run();
            return;
        }
        traceLeaves("editor-start", leaves.size());
        final int[] remaining = {leaves.size()};
        MotionTokens motion = MotionTokens.standard();
        for (int i = 0; i < leaves.size(); i++) {
            View leaf = leaves.get(i);
            float originalRotation = leaf.getRotation();
            boolean[] completed = {false};
            Runnable completeLeaf = () -> {
                if (completed[0]) return;
                completed[0] = true;
                leaf.animate().setListener(null);
                leaf.setTranslationX(0f);
                leaf.setTranslationY(0f);
                leaf.setRotation(originalRotation);
                leaf.setAlpha(1f);
                if (--remaining[0] == 0) {
                    traceLeaves("editor-end", leaves.size());
                    finished.run();
                }
            };
            leaf.animate().translationX(style.dp(motion.leafFlightXDp + i * 10))
                    .translationY(style.dp(motion.leafFlightYDp + i * 6))
                    .rotation(originalRotation + motion.leafFlightRotationDegrees).alpha(0f)
                    .setDuration(motion.leafFlightDurationMs)
                    .setInterpolator(new android.view.animation.PathInterpolator(.2f, .7f, .3f, 1f))
                    .setListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationCancel(Animator animation) {
                            completeLeaf.run();
                        }

                        @Override public void onAnimationEnd(Animator animation) {
                            completeLeaf.run();
                        }
                    }).start();
        }
    }

    private static void trace(String kind, String detail) {
        if (PresentationTrace.enabled())
            PresentationTrace.emit("dashboard-motion", kind, detail);
    }

    private static void traceLeaves(String kind, int count) {
        if (PresentationTrace.enabled())
            PresentationTrace.emit("dashboard-motion", kind, "leaves=" + count);
    }

    private void mount(NavigationDestination destination, boolean useCompose) {
        if (mounted != null && mounted.isTaskList() && !composeMounted && overview != null)
            listPositions.put(mounted, overview.scrollPosition(scroll));
        if (composeToday != null && !useCompose) {
            composeToday.closeTransientState();
            composeToday.setVisibility(View.GONE);
        }
        if (composeMounted != useCompose) rewardAnchors.clearDynamic();
        composeMounted = useCompose;
        if (detailControls != null) detailControls.hide();
        selectedKey = null;
        boundDashboard = null;
        boundCatalog = null;
        boundPalette = null;
        boundOrder = null;
        content.removeAllViews();
        if (assistant != null) assistant.setVisibility(destination == NavigationDestination.ASSISTANT ? View.VISIBLE : View.GONE);
        scroll.setVisibility(useCompose || destination == NavigationDestination.MANAGEMENT || destination == NavigationDestination.ASSISTANT
                ? View.GONE : View.VISIBLE);
        if (taskManagement != null) {
            if (destination != NavigationDestination.MANAGEMENT) taskManagement.closeTransientState();
            taskManagement.setVisibility(destination == NavigationDestination.MANAGEMENT
                    ? View.VISIBLE : View.GONE);
        }
        mounted = destination;
        if (destination.isTaskList()) {
            if (useCompose) mountComposeToday();
            else mountToday();
        } else if (destination == NavigationDestination.MANAGEMENT) {
            content.setPadding(0, 0, 0, 0);
            if (taskManagement == null) {
                taskManagement = new TaskManagementComposeHostView(context);
                taskManagement.setId(R.id.all_tasks_compose_host);
            }
            ViewGroupParent.mountBesideScroll(scroll, content, taskManagement);
        } else if (destination == NavigationDestination.ASSISTANT) {
            if (assistant == null) {
                assistant = new SecretaryComposeHostView(context);
                assistant.setId(R.id.secretary_host);
            }
            ViewGroupParent.mountBesideScroll(scroll, content, assistant);
        } else {
            content.setPadding(0, 0, 0, 0);
            if (options == null) options = new OptionsView(context, optionsActions);
            content.addView(options, new LinearLayout.LayoutParams(-1, -2));
        }
        if (destination.isTaskList() && !useCompose)
            androidx.core.view.OneShotPreDrawListener.add(scroll, () -> {
                if (mounted == destination && !composeMounted) overview.restorePosition(scroll, listPositions.get(destination));
            });
        else if (!destination.isTaskList() && destination != NavigationDestination.MANAGEMENT) scroll.scrollTo(0, 0);
    }

    public SecretaryComposeHostView assistant() {
        return assistant;
    }

    private static final class ViewGroupParent {
        private ViewGroupParent() { }

        static void mountBesideScroll(ScrollView scroll, LinearLayout fallback,
                                      View host) {
            if (host.getParent() != null) return;
            if (scroll.getParent() instanceof LinearLayout) {
                LinearLayout parent = (LinearLayout) scroll.getParent();
                int index = parent.indexOfChild(scroll) + 1;
                parent.addView(host, index,
                        new LinearLayout.LayoutParams(-1, 0, 1));
            } else {
                // Renderer unit tests mount only the scroll content, without the production shell.
                fallback.addView(host, new LinearLayout.LayoutParams(-1, -2));
            }
        }
    }


    public void rejectPendingDrop() {
        if (composeMounted && composeToday != null) composeToday.rejectPendingDrop();
        else if (overview != null) overview.rejectPendingDrop();
    }

    public void dispose() {
        if (detailControls != null) detailControls.hide();
        if (composeToday != null) composeToday.dispose();
    }

    public boolean handleTodayBack() {
        if (mounted == null || !mounted.isTaskList() || selectedKey == null) return false;
        todayActions.emit(TodayAction.showOverview());
        return true;
    }

    private void mountComposeToday() {
        if (composeToday == null) {
            composeToday = new TodayComposeHostView(context);
            composeToday.setId(R.id.today_compose_host);
        }
        ViewGroupParent.mountBesideScroll(scroll, content, composeToday);
        composeToday.setVisibility(View.VISIBLE);
    }

    private void mountToday() {
        if (detailControls == null) detailControls = new TodayDetailControls(context, todayActions);
        content.setPadding(style.dp(14), 0, style.dp(14), style.dp(14));
        overview = new TodayOverviewView(context, todayActions, rewardAnchors);
        listControls = new TaskListControls(context, listActions);
        content.addView(listControls);
        listRule = new View(context);
        LinearLayout.LayoutParams ruleParams = new LinearLayout.LayoutParams(-1, style.dp(1));
        ruleParams.bottomMargin = style.dp(8);
        content.addView(listRule, ruleParams);
        content.addView(overview, new LinearLayout.LayoutParams(-1, -2));
        completedToday = new CompletedTodayView(context, todayActions);
        LinearLayout.LayoutParams completedParams = new LinearLayout.LayoutParams(-1, -2);
        completedParams.topMargin = style.dp(7);
        content.addView(completedToday, completedParams);
    }

    private void bindToday(TodayScreenState state, DayPalette palette, TaskListCatalog catalog, Boolean order) {
        TodayUiModel dashboard = state.today();
        FocusTaskUiModel selected = dashboard.focus;
        String key = selected == null ? null : selected.actionTarget.item.key();
        boolean changed = !java.util.Objects.equals(selectedKey, key);
        String anchorKey = key == null ? selectedKey : key;
        View anchor = changed && anchorKey != null ? overview.header(anchorKey) : null;
        int before = anchor == null ? 0 : windowY(anchor);
        selectedKey = key;
        // Timer and input snapshots retain these immutable list inputs.
        boolean listChanged = boundDashboard != dashboard || boundCatalog != catalog || boundPalette != palette
                || !java.util.Objects.equals(boundOrder, order);
        if (listChanged) {
            boundDashboard = dashboard;
            boundCatalog = catalog;
            boundPalette = palette;
            boundOrder = order;
            boolean all = mounted == NavigationDestination.ALL_TASKS;
            boolean priority = TaskListStateOwner.priorityFor(all, order);
            listRule.setBackgroundColor(UiStyle.alpha(context.getColor(R.color.journal_canopy_edge), .60f));
            listControls.bind(all, order, catalog.filter, palette,
                    scope -> navigate.accept(scope ? NavigationDestination.ALL_TASKS : NavigationDestination.TODAY),
                    () -> navigate.accept(NavigationDestination.MANAGEMENT));
            rewardAnchors.clearDynamic();
            overview.bind(dashboard, palette, catalog, all, priority, taskManagementActions);
            completedToday.bind(dashboard.completedToday, palette);
        }
        if (selected != null && overview.header(key) == null && (!dashboard.openTasks.isEmpty() || !dashboard.otherTasks.isEmpty()))
            selected = null;
        if (listChanged) {
            if (selected == null) detailControls.hide();
            else detailControls.bind(dashboard, palette);
        }
        FocusCardUiModel model = selected == null ? null : new FocusCardUiModel(selected, state.feature.focus,
                palette, state.focusStepLimit, state.repetitionInput, state.feature.reorder, state.timers, true);
        overview.bindDetails(key, model, detailControls, scrollHost);
        if (anchor != null && anchor.isShown())
            androidx.core.view.OneShotPreDrawListener.add(scroll, () -> {
                if (java.util.Objects.equals(key, selectedKey) && anchor.isAttachedToWindow())
                    scroll.scrollBy(0, windowY(anchor) - before);
            });
    }

    private static int windowY(View view) {
        int[] location = new int[2];
        view.getLocationInWindow(location);
        return location[1];
    }
}
