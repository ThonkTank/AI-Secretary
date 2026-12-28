package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.presentation.today.TodayComposeHostView;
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
    private TodayComposeHostView taskList;

    void enableComposeList(java.util.function.Supplier<java.time.LocalDate> date, Runnable add) {
        taskList = new TodayComposeHostView(context, date, add, todayActions, taskManagementActions,
                listActions, () -> navigate.accept(NavigationDestination.MANAGEMENT), rewardAnchors);
        taskList.setId(R.id.today_compose_host);
    }

    boolean usesComposeList() { return taskList != null; }

    public void setNavigate(java.util.function.Consumer<NavigationDestination> navigate) {
        this.navigate = navigate;
    }

    private final EdgeAutoScroller.ScrollHost scrollHost;
    private TodayOverviewView overview;
    private TodayDetailControls detailControls;
    private String selectedKey;
    private TodayUiModel boundDashboard;
    private TaskListCatalog boundCatalog;
    private Boolean boundOrder;
    private DayPalette boundPalette;
    private final java.util.EnumMap<TaskListScope, TodayOverviewView.ScrollPosition> listPositions =
            new java.util.EnumMap<>(TaskListScope.class);
    private androidx.core.view.OneShotPreDrawListener pendingRestore;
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

    public void render(AppShellScreenState shell, TodayScreenState todayState,
                       TaskManagementUiState taskManagementState,
                       OptionsScreenState optionsState) {
        render(shell, todayState, taskManagementState, optionsState, false);
    }

    void render(AppShellScreenState shell, TodayScreenState todayState,
                TaskManagementUiState taskManagementState, OptionsScreenState optionsState,
                boolean catalogLoading) {
        if (mounted != shell.navigation) mount(shell.navigation);
        if (shell.navigation.isTaskList()) {
            bindToday(todayState, shell.palette,
                    taskManagementState == null ? TaskListCatalog.empty() : taskManagementState.listCatalog,
                    taskManagementState == null ? null : taskManagementState.presentation.priorityOrder,
                    catalogLoading);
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
        if (taskList != null && taskList.isShown()) leaves.add(taskList);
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

    private void mount(NavigationDestination destination) {
        savePosition();
        if (detailControls != null) detailControls.hide();
        selectedKey = null;
        boundDashboard = null;
        boundCatalog = null;
        boundPalette = null;
        content.removeAllViews();
        if (assistant != null) assistant.setVisibility(destination == NavigationDestination.ASSISTANT ? View.VISIBLE : View.GONE);
        if (taskList != null && !destination.isTaskList()) {
            taskList.closeTransientState();
            taskList.setVisibility(View.GONE);
        }
        scroll.setVisibility((taskList != null && destination.isTaskList())
                || destination == NavigationDestination.MANAGEMENT || destination == NavigationDestination.ASSISTANT
                ? View.GONE : View.VISIBLE);
        if (taskManagement != null) {
            if (destination != NavigationDestination.MANAGEMENT) taskManagement.closeTransientState();
            taskManagement.setVisibility(destination == NavigationDestination.MANAGEMENT
                    ? View.VISIBLE : View.GONE);
        }
        mounted = destination;
        if (destination.isTaskList() && taskList != null) {
            ViewGroupParent.mountBesideScroll(scroll, content, taskList);
            taskList.setVisibility(View.VISIBLE);
        } else if (destination.isTaskList()) mountToday();
        else if (destination == NavigationDestination.MANAGEMENT) {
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
        if (!destination.isTaskList() && destination != NavigationDestination.MANAGEMENT) scroll.scrollTo(0, 0);
    }

    private void savePosition() {
        if (taskList != null) return;
        if (pendingRestore != null) {
            // A second switch before layout must not overwrite the undrawn scope's anchor.
            pendingRestore.removeListener();
            pendingRestore = null;
        } else if (boundDashboard != null) {
            listPositions.put(boundDashboard.scope, overview.scrollPosition(scroll));
        }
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

    public TaskHeaderActions taskHeader(String key) {
        if (boundDashboard == null) return null;
        var row = TaskListProjection.header(boundDashboard, boundCatalog, key);
        return row == null ? null : new TaskHeaderActions(context, row, key.equals(selectedKey), todayActions);
    }

    public void rejectPendingDrop() {
        if (taskList != null) taskList.rejectPendingDrop();
        if (overview != null) overview.rejectPendingDrop();
    }

    public void dispose() {
        if (taskList != null) taskList.disposeComposition();
        if (detailControls != null) detailControls.hide();
    }

    public boolean handleTodayBack() {
        if (mounted == null || !mounted.isTaskList() || selectedKey == null) return false;
        todayActions.emit(new TodayAction.ShowOverview());
        return true;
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

    private void bindToday(TodayScreenState state, DayPalette palette, TaskListCatalog catalog,
                           Boolean order, boolean catalogLoading) {
        TodayUiModel dashboard = state.today();
        if (taskList != null) {
            boundDashboard = dashboard;
            boundCatalog = catalog;
            selectedKey = dashboard.focus == null ? null : dashboard.focus.actionTarget.item.key();
            taskList.bind(state, palette, catalog, order, catalogLoading);
            return;
        }
        boolean switching = boundDashboard == null || boundDashboard.scope != dashboard.scope;
        if (switching) {
            savePosition();
            completedToday.collapse();
            pendingRestore = androidx.core.view.OneShotPreDrawListener.add(scroll, () -> {
                pendingRestore = null;
                overview.restorePosition(scroll, listPositions.get(dashboard.scope));
            });
        }
        FocusTaskUiModel selected = dashboard.focus;
        String key = selected == null ? null : selected.actionTarget.item.key();
        boolean changed = !java.util.Objects.equals(selectedKey, key);
        String anchorKey = key == null ? selectedKey : key;
        View anchor = !switching && changed && anchorKey != null ? overview.header(anchorKey) : null;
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
            boolean priority = dashboard.scope.priorityFor(order);
            listRule.setBackgroundColor(UiStyle.alpha(context.getColor(R.color.journal_canopy_edge), .60f));
            listControls.bind(dashboard.scope, order, catalog.filter, palette,
                    scope -> todayActions.emit(new TodayAction.ChooseScope(scope)),
                    () -> navigate.accept(NavigationDestination.MANAGEMENT));
            rewardAnchors.clearDynamic();
            overview.bind(dashboard, palette, catalog, priority, taskManagementActions);
            completedToday.bind(dashboard.completedToday, palette);
        }
        if (selected != null && overview.header(key) == null)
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
                if (boundDashboard != null && boundDashboard.scope == dashboard.scope
                        && java.util.Objects.equals(key, selectedKey) && anchor.isAttachedToWindow())
                    scroll.scrollBy(0, windowY(anchor) - before);
            });
    }

    private static int windowY(View view) {
        int[] location = new int[2];
        view.getLocationInWindow(location);
        return location[1];
    }
}
