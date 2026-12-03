package de.thonktank.autosecretary;

import de.thonktank.autosecretary.ui.today.HeaderView;
import de.thonktank.autosecretary.ui.today.TodayDialogHost;
import de.thonktank.autosecretary.presentation.editor.StepEditorComposeHostView;
import de.thonktank.autosecretary.presentation.editor.TaskEditorRequestHost;

import de.thonktank.autosecretary.presentation.alltasks.AllTasksAction;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksRequestHost;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksScreenState;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksUiState;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksViewModel;
import de.thonktank.autosecretary.presentation.legacy.LegacyStateFlowBinder;
import de.thonktank.autosecretary.presentation.editor.TaskEditorComposeHostView;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import de.thonktank.autosecretary.presentation.navigation.TaskEditorNavigator;
import de.thonktank.autosecretary.presentation.options.OptionsAction;
import de.thonktank.autosecretary.presentation.options.OptionsRequestHost;
import de.thonktank.autosecretary.presentation.options.OptionsScreenState;
import de.thonktank.autosecretary.presentation.options.OptionsViewModel;
import de.thonktank.autosecretary.presentation.shell.AppShellAction;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
import de.thonktank.autosecretary.presentation.secretary.SecretaryScreenBinding;
import de.thonktank.autosecretary.presentation.shell.AppShellScreenState;
import de.thonktank.autosecretary.presentation.shell.AppShellViewModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayScreenState;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;

import android.Manifest;
import android.animation.LayoutTransition;
import android.app.AlertDialog;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import de.thonktank.autosecretary.update.presentation.UpdateDialogs;
import de.thonktank.autosecretary.update.presentation.UpdatePlatform;

/** Lifecycle host for the state-driven dashboard view hierarchy. */
public class MainActivity extends ComponentActivity {
    public static final String CONFIRM_TASK = "confirm_task";
    public static final String CONFIRM_TASK_TITLE = "confirm_task_title";
    public static final String OPEN_EDITOR = "open_editor";
    private TodayDialogHost todayDialogs;
    private AppContainer container;
    private TodayViewModel todayViewModel;
    private AppShellViewModel shellViewModel;
    private TaskEditorViewModel editorViewModel;
    private AllTasksViewModel allTasksViewModel;
    private OptionsViewModel optionsViewModel;
    private SecretaryScreenBinding secretaryScreen;

    private TaskEditorNavigator editorNavigator;
    private AlertDialog creationDialog;
    private OptionsRequestHost optionsRequests;
    private AppShellScreenState shellState;
    private TodayScreenState todayState;
    private OptionsScreenState optionsState;
    private ForestBackdropView forest;
    private HeaderView header;
    private FooterNavigationView footer;
    private ScrollView scroll;
    private DashboardRenderer renderer;
    private FrameLayout root;
    private LinearLayout dashboardScreen;
    private LinearLayout dashboardContent;
    private AllTasksUiState allTasksState = AllTasksUiState.empty();
    private TaskEditorScreenState editorState;
    private AllTasksRequestHost allTasksRequests;
    private TaskEditorRequestHost editorRequests;
    private String handledRewardEffectId;
    private TaskEditorCoordinator editorCoordinator;
    private int systemTopInset;
    private final RewardAnchorRegistry rewardAnchors = new RewardAnchorRegistry();
    private RewardAnimator rewardAnimator;

    private final ActivityResultLauncher<String> calendarPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                syncCalendarPermission();
            });

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted ->
                    openExactAlarmPermissionIfNeeded());

    private final ActivityResultLauncher<Intent> installPermission = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (optionsRequests != null) optionsRequests.installPermissionReturned();
            });

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (DiagnosticBootstrap.isDiagnosing()) { finish(); return; }
        if (PresentationTrace.enabled()) PresentationTrace.emit("main-host", "create",
                "saved=" + (savedInstanceState != null));
        container = AutoSecretaryApplication.from(this).container();
        container.timers.reconcile();
        EdgeToEdge.enable(this);
        buildShell();
        editorViewModel = new ViewModelProvider(this,
                new TaskEditorViewModel.Factory(container)).get(TaskEditorViewModel.class);
        editorNavigator = new TaskEditorNavigator(editorViewModel, this::prepareEditorFlight,
                this::chooseCreation);
        shellViewModel = new ViewModelProvider(this,
                new AppShellViewModel.Factory(container)).get(AppShellViewModel.class);
        todayViewModel = new ViewModelProvider(this,
                new TodayViewModel.Factory(container, shellViewModel::requestEditor)).get(TodayViewModel.class);
        allTasksViewModel = new ViewModelProvider(this,
                new AllTasksViewModel.Factory(container, shellViewModel::requestEditor)).get(AllTasksViewModel.class);
        optionsViewModel = new ViewModelProvider(this,
                new OptionsViewModel.Factory(container)).get(OptionsViewModel.class);
        shellState = shellViewModel.state().getValue();
        todayState = todayViewModel.state().getValue();
        optionsState = optionsViewModel.state().getValue();
        renderer = new DashboardRenderer(this, scroll, dashboardContent,
                todayViewModel::dispatch,
                optionsViewModel::dispatch, versionName(),
                rewardAnchors, allTasksViewModel::dispatch);
        renderer.setNavigate(destination -> shellViewModel.dispatch(AppShellAction.destinationSelected(destination)));
        editorRequests = new TaskEditorRequestHost(this,
                id -> editorViewModel.dispatch(TaskEditorAction.acknowledgeRequest(id)));
        allTasksRequests = new AllTasksRequestHost(this, allTasksViewModel::dispatch, renderer::rejectPendingDrop);
        todayDialogs = new TodayDialogHost(this, findViewById(R.id.step_quick_editor_host),
                todayViewModel, allTasksViewModel::dispatch, renderer::taskHeader,
                renderer::rejectPendingDrop, this::requestTimerPermissions, savedInstanceState);
        editorState = editorViewModel.state().getValue();
        editorCoordinator = new TaskEditorCoordinator(this, root, dashboardScreen,
                new TaskEditorComposeHostView.Listener() {
                    @Override public void onDraftChanged(EditorUiState draft) {
                        editorViewModel.dispatch(TaskEditorAction.draftChanged(draft));
                    }
                    @Override public void onSave(EditorUiState draft) {
                        editorViewModel.dispatch(TaskEditorAction.save(draft));
                    }
                    @Override public void onDelete(String taskId) {
                        editorViewModel.dispatch(TaskEditorAction.delete(taskId));
                    }

                    @Override public void onDismiss() {
                        editorViewModel.dispatch(TaskEditorAction.dismiss());
                    }
                });
        UpdateDialogs updateDialogs = new AndroidUpdateDialogs(this);
        UpdatePlatform updatePlatform = new AndroidUpdatePlatform(this, installPermission,
                container.updateInstaller, container.logger,
                container.updateConfiguration.repositoryOwner,
                container.updateConfiguration.repositoryName);
        optionsRequests = new OptionsRequestHost(this, optionsViewModel, updateDialogs, updatePlatform,
                () -> calendarPermission.launch(Manifest.permission.READ_CALENDAR));
        LegacyStateFlowBinder.observe(this, shellViewModel.state(), this::renderShellState);
        LegacyStateFlowBinder.observe(this, todayViewModel.state(), this::renderTodayState);
        LegacyStateFlowBinder.observe(this, editorViewModel.state(), this::renderEditorState);
        LegacyStateFlowBinder.observe(this, allTasksViewModel.state(),
                this::renderAllTasksState);
        LegacyStateFlowBinder.observe(this, optionsViewModel.state(), this::renderOptionsState);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (editorCoordinator != null && editorCoordinator.handleBack()) return;
                if (shellState.navigation == NavigationDestination.MANAGEMENT
                        || shellState.navigation == NavigationDestination.ASSISTANT) {
                    shellViewModel.dispatch(AppShellAction.destinationSelected(shellViewModel.taskListDestination()));
                    return;
                }
                if (renderer != null && renderer.handleTodayBack()) return;
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
        LegacyStateFlowBinder.observe(this, shellViewModel.editorTarget(), this::openEditorTarget);
        handleLaunchIntent();
        syncCalendarPermission();
    }

    @Override protected void onResume() {
        super.onResume();
        if (PresentationTrace.enabled()) PresentationTrace.emit("main-host", "resume", "");
        if (todayViewModel != null) {
            syncCalendarPermission();
            todayViewModel.setFlowForeground(true);
            container.clockInvalidations.materializeForeground();
        }
        if (optionsViewModel != null) optionsViewModel.dispatch(OptionsAction.resumed());
        if (container != null) container.timers.refreshCapabilities();
    }

    @Override protected void onPause() {
        if (todayViewModel != null) todayViewModel.setFlowForeground(false);
        if (PresentationTrace.enabled()) PresentationTrace.emit("main-host", "pause", "");
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (PresentationTrace.enabled()) PresentationTrace.emit("main-host", "window-focus",
                "value=" + hasFocus);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (todayDialogs != null) todayDialogs.saveInstanceState(outState);
    }

    @Override protected void onDestroy() {
        if (PresentationTrace.enabled()) PresentationTrace.emit("main-host", "destroy", "");
        if (creationDialog != null) creationDialog.dismiss();
        if (todayDialogs != null) todayDialogs.dismiss();
        if (renderer != null) renderer.dispose();
        if (rewardAnimator != null) rewardAnimator.dispose();
        if (editorCoordinator != null) editorCoordinator.dispose();
        super.onDestroy();
    }

    private void buildShell() {
        UiStyle style = new UiStyle(this);
        root = new FrameLayout(this);
        forest = ForestBackdropView.forJournal(this);
        root.addView(forest, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout screen = new LinearLayout(this);
        dashboardScreen = screen;
        screen.setId(R.id.dashboard_screen);
        screen.setOrientation(LinearLayout.VERTICAL);
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        header = new HeaderView(this, this::openEditorWithFlight);
        rewardAnchors.register(RewardAnchorKey.head(), header.rewardAnchor());
        screen.addView(header, new LinearLayout.LayoutParams(-1,
                getResources().getDimensionPixelSize(R.dimen.header_height)));
        scroll = new ScrollView(this);
        scroll.setId(R.id.dashboard_scroll);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        dashboardContent = content;
        content.setId(R.id.dashboard_content);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutTransition(new LayoutTransition());
        // The scroll range belongs to the measured content, including offscreen rows.
        content.getLayoutTransition().setAnimateParentHierarchy(false);
        content.getLayoutTransition().setDuration(MotionTokens.standard().stateChangeDurationMs);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        footer = new FooterNavigationView(this, destination -> {
            if (shellViewModel != null)
                shellViewModel.dispatch(AppShellAction.destinationSelected(destination == NavigationDestination.TODAY
                        ? shellViewModel.taskListDestination() : destination));
        });
        screen.addView(footer, new LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT));
        rewardAnimator = new RewardAnimator(root, header, rewardAnchors);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            systemTopInset = bars.top;
            screen.setPadding(bars.left, bars.top, bars.right, 0);
            footer.setBottomInset(bars.bottom);
            if (editorCoordinator != null) editorCoordinator.setInsets(bars.top, bars.bottom);
            return insets;
        });
        StepEditorComposeHostView stepEditor = new StepEditorComposeHostView(this);
        stepEditor.setId(R.id.step_quick_editor_host);
        root.addView(stepEditor, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
        DayPalette initial = DayPalette.at(container.clock.time(), DayPalette.Mode.AUTO);
        forest.setPalette(initial);
        header.bind(container.clock.time(), initial, TodayUiModel.empty().xpProgress);
        footer.bind(NavigationDestination.TODAY, initial);
    }

    private void renderShellState(AppShellScreenState state) {
        if (state == null) return;
        shellState = state;
        todayViewModel.showAllExecutions(shellViewModel.taskListDestination() == NavigationDestination.ALL_TASKS);
        render();
    }

    private void renderTodayState(TodayScreenState state) {
        if (state == null) return;
        todayState = state;
        render();
        handleRewardEffects(state.rewards);
    }

    private void render() {
        if (shellState == null || todayState == null || optionsState == null) return;
        if (PresentationTrace.enabled()) PresentationTrace.emit("dashboard", "render",
                "navigation=" + shellState.navigation + " loading=" + todayState.loading
                        + " editorOpen=" + editorState.content.open);
        forest.setPalette(shellState.palette);
        todayDialogs.render(shellState.navigation.isTaskList() && !editorState.content.open, shellState.palette);
        header.setVisibility(shellState.navigation == NavigationDestination.ASSISTANT ? View.GONE : View.VISIBLE);
        if (shellState.navigation.isTaskList()) {
            header.bindOverview(container.clock.now().toLocalDate(), shellState.palette, todayState.today().xpProgress);
        } else {
            header.bind(container.clock.time(), shellState.palette, todayState.today().xpProgress);
        }
        footer.bind(shellState.navigation, shellState.palette);
        renderer.render(shellState, todayState, allTasksState, optionsState);
        if (shellState.navigation == NavigationDestination.ASSISTANT) {
            if (secretaryScreen == null) {
                SecretaryViewModel model = new ViewModelProvider(this, new SecretaryViewModel.Factory(container))
                        .get(SecretaryViewModel.class);
                secretaryScreen = new SecretaryScreenBinding(this, model, container.clock::today,
                        () -> todayViewModel.state().getValue().today(), this::openChatTask);
            }
            secretaryScreen.show(renderer.assistant(), shellState.palette);
        } else if (secretaryScreen != null) {
            secretaryScreen.hide();
        }
        FooterNavigationView.styleSystemBars(getWindow(), shellState.palette);
        editorCoordinator.render(editorState, shellState.palette,
                container.clock.today());
    }

    private void openChatTask(String key) {
        TodayUiModel day = todayViewModel.state().getValue().today();
        java.util.List<TodayUiModel.OpenTask> tasks = new java.util.ArrayList<>(day.openTasks);
        tasks.addAll(day.otherTasks);
        for (var task : tasks) if (task.row.actionTarget.item.key().equals(key)) {
            boolean all = !day.openTasks.contains(task);
            if (allTasksState != null && !de.thonktank.autosecretary.presentation.alltasks.TaskListProjection
                    .rows(day, allTasksState, all, false).stream().anyMatch(row -> row.entry() != null
                    && row.entry().task != null && key.equals(row.entry().task.actionTarget.item.key()))) {
                allTasksViewModel.dispatch(AllTasksAction.resetFilters());
                allTasksViewModel.dispatch(AllTasksAction.queryChanged(""));
            }
            shellViewModel.dispatch(AppShellAction.destinationSelected(all
                    ? NavigationDestination.ALL_TASKS : NavigationDestination.TODAY));
            todayViewModel.showAllExecutions(all);
            var focus = todayViewModel.state().getValue().today().focus;
            if (focus == null || !focus.actionTarget.item.key().equals(key))
                todayViewModel.dispatch(TodayAction.selectTask(task.row.actionTarget));
            return;
        }
    }

    private void openEditorTarget(AppDestination target) {
        if (target == null || target != shellViewModel.editorTarget().getValue()) return;
        if (editorViewModel.state().getValue().content.open) {
            shellViewModel.consumeEditorTarget(target);
            return;
        }
        if (((AppDestination.TaskEditor) target).taskId != null)
            shellViewModel.consumeEditorTarget(target);
        editorNavigator.navigate(target);
    }

    private void chooseCreation(Runnable createTask) {
        if (creationDialog != null && creationDialog.isShowing()) return;
        AppDestination target = shellViewModel.editorTarget().getValue();
        creationDialog = new AlertDialog.Builder(this)
                .setItems(new String[]{"Aufgabe", "Ablauf"}, (dialog, choice) -> {
                    if (!shellViewModel.consumeEditorTarget(target)) return;
                    if (choice == 0) createTask.run();
                    else startActivity(new Intent(this, FlowSetupActivity.class));
                })
                .setOnCancelListener(dialog -> shellViewModel.consumeEditorTarget(target))
                .show();
    }

    private void openEditorWithFlight() {
        if (shellViewModel != null) shellViewModel.requestEditor(AppDestination.newTaskFromHeader());
    }

    private void prepareEditorFlight() {
        if (renderer == null || shellState == null
                || !shellState.navigation.isTaskList()) return;
        editorCoordinator.deferNextOpen();
        renderer.animateEditorTransition(editorCoordinator::completeDeferredOpen);
    }

    private void renderAllTasksState(AllTasksScreenState state) {
        if (state == null) return;
        allTasksState = state.content;
        render();
        allTasksRequests.show(state.firstRequest());
    }

    private void renderEditorState(TaskEditorScreenState state) {
        if (state == null) return;
        editorState = state;
        if (shellState != null) {
            todayDialogs.render(shellState.navigation.isTaskList() && !editorState.content.open, shellState.palette);
            editorCoordinator.render(state, shellState.palette, container.clock.today());
        }
        editorRequests.show(state.firstRequest());
    }

    private void renderOptionsState(OptionsScreenState state) {
        if (state == null) return;
        optionsState = state;
        render();
        optionsRequests.show(state.firstRequest());
    }

    private void requestTimerPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        openExactAlarmPermissionIfNeeded();
    }

    private void openExactAlarmPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        AlarmManager alarms = getSystemService(AlarmManager.class);
        if (alarms.canScheduleExactAlarms()) return;
        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + getPackageName())));
    }

    private void handleRewardEffects(RewardEffectQueue.Snapshot snapshot) {
        if (snapshot == null || shellState == null || rewardAnimator == null) return;
        RewardEffect effect = snapshot.first();
        if (effect == null) {
            handledRewardEffectId = null;
            return;
        }
        if (effect.id.equals(handledRewardEffectId)) return;
        handledRewardEffectId = effect.id;
        rewardAnimator.play(effect, shellState.palette, systemTopInset, () -> {
            handledRewardEffectId = null;
            todayViewModel.dispatch(TodayAction.acknowledgeReward(effect.id));
        });
    }

    private void syncCalendarPermission() {
        if (optionsViewModel == null) return;
        boolean granted = checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
        optionsViewModel.dispatch(OptionsAction.permissionObserved(granted,
                shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)));
    }

    private void handleLaunchIntent() {
        String confirmTask = getIntent().getStringExtra(CONFIRM_TASK);
        String confirmTitle = getIntent().getStringExtra(CONFIRM_TASK_TITLE);
        getIntent().removeExtra(CONFIRM_TASK);
        getIntent().removeExtra(CONFIRM_TASK_TITLE);
        if (confirmTask != null)
            todayViewModel.dispatch(TodayAction.requestClose(confirmTask,
                    confirmTitle == null ? getString(R.string.this_project) : confirmTitle));
        boolean openEditor = getIntent().getBooleanExtra(OPEN_EDITOR, false);
        getIntent().removeExtra(OPEN_EDITOR);
        if (openEditor) shellViewModel.requestEditor(AppDestination.newTask());
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException error) {
            container.logger.error("MainActivity", "Could not read installed version", error);
            return "0.1.0";
        }
    }


}
