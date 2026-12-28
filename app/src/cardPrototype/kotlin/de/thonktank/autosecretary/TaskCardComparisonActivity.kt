package de.thonktank.autosecretary

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import de.thonktank.autosecretary.presentation.editor.StepEditorComposeHostView
import de.thonktank.autosecretary.presentation.editor.TaskEditorRequestHost
import de.thonktank.autosecretary.presentation.legacy.LifecycleFlowBinder
import de.thonktank.autosecretary.presentation.management.TaskManagementRequestHost
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction
import de.thonktank.autosecretary.presentation.today.TodayComposeHostView
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel
import de.thonktank.autosecretary.ui.today.TaskListControls
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayScreenState
import de.thonktank.autosecretary.presentation.today.TodayUiModel
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.TaskHeaderActions
import de.thonktank.autosecretary.ui.today.HeaderView
import de.thonktank.autosecretary.ui.today.TodayDetailControls
import de.thonktank.autosecretary.ui.today.TodayDialogHost
import de.thonktank.autosecretary.ui.today.TodayOverviewView
import de.thonktank.autosecretary.ui.today.compose.TaskCardPrototype
import de.thonktank.autosecretary.ui.leaf.WoodGrainView
import java.time.LocalTime

/** Isolated A/B host. Both renderers consume the same real Today owner and Room transactions. */
class TaskCardComparisonActivity : ComponentActivity() {
    lateinit var session: CardPrototypeSession
        private set
    lateinit var scroll: ScrollView
        private set
    var renderer: String = "native"
        private set
    private val palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
    private val anchors = RewardAnchorRegistry()
    private lateinit var root: FrameLayout
    private lateinit var screen: LinearLayout
    private lateinit var surface: FrameLayout
    private lateinit var scrollHost: EdgeAutoScroller.ScrollHost
    private lateinit var header: HeaderView
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var advance: Button
    private lateinit var timerProbe: Button
    private lateinit var rendererButton: Button
    private lateinit var dialogs: TodayDialogHost
    private lateinit var taskEditor: TaskEditorCoordinator
    private lateinit var rewardAnimator: RewardAnimator
    var native: TodayOverviewView? = null
        private set
    private var listHost: TodayComposeHostView? = null
    private var toolbar: TaskListControls? = null
    private val isList get() = session.scenario == "list"
    private var compose: ComposeView? = null
    private var controls: TodayDetailControls? = null
    private var lastNativeDashboard: TodayUiModel? = null
    private var card by mutableStateOf<Card?>(null)
    private var selectionApplied = false
    private var generation = 0L
    private var reportedDrawn = false
    private var initialGraphics: ViewTreeObserver.OnPreDrawListener? = null
    private var graphicsTimeout: Runnable? = null
    private var graphicsWaitSerial = 0L
    private var activeReward: String? = null
    private var topInset = 0
    private var restoredScroll = 0
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private data class Card(val row: TimelineTaskUiModel, val detail: FocusCardUiModel?,
                            val fingerprint: String, val generation: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        renderer = validRenderer(savedInstanceState?.getString("renderer")
            ?: intent.getStringExtra("renderer") ?: "native")
        selectionApplied = savedInstanceState?.getBoolean("selectionApplied") ?: false
        restoredScroll = savedInstanceState?.getInt("cardScroll") ?: 0
        val scenario = intent.getStringExtra("scenario") ?: "training"
        session = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == CardPrototypeSession::class.java)
                @Suppress("UNCHECKED_CAST")
                return CardPrototypeSession(applicationContext, scenario) as T
            }
        })[CardPrototypeSession::class.java]
        buildScreen()
        val stepEditor = StepEditorComposeHostView(this).also { it.id = R.id.step_quick_editor_host }
        root.addView(stepEditor, FrameLayout.LayoutParams(0, 0))
        dialogs = TodayDialogHost(this, stepEditor, session.today,
            session.management::dispatch, ::taskHeader, { native?.rejectPendingDrop(); listHost?.rejectPendingDrop() },
            ::requestTimerPermission, savedInstanceState)
        taskEditor = TaskEditorCoordinator(this, root, screen, session.editor::dispatch)
        val editorRequests = TaskEditorRequestHost(this) { id ->
            session.editor.dispatch(TaskEditorAction.acknowledgeRequest(id))
        }
        val managementRequests = TaskManagementRequestHost(this,
            session.management::dispatch, { native?.rejectPendingDrop(); listHost?.rejectPendingDrop() })
        rewardAnimator = RewardAnimator(root, anchors)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (taskEditor.handleBack()) return
                if (currentState().stepDialog != null) {
                    session.today.cancelStepDialog()
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
        mountRenderer()
        LifecycleFlowBinder.observe(this, session.today.state()) { render(it) }
        LifecycleFlowBinder.observe(this, session.editor.state()) {
            taskEditor.render(it, palette, session.clock.today())
            editorRequests.show(it.firstRequest())
            dialogs.render(!it.content.open, palette)
        }
        LifecycleFlowBinder.observe(this, session.management.state()) {
            managementRequests.show(it.firstRequest())
            if (isList) render(currentState())
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topInset = bars.top
            screen.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            taskEditor.setInsets(bars.top, bars.bottom)
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun buildScreen() {
        root = FrameLayout(this)
        // The same artwork in both runs. Infinite background animation is measured by its own
        // existing tests; keeping it static isolates the task-card comparison.
        root.addView(object : View(this) {
            private val artwork = ForestArtworkRenderer().also { it.setPalette(palette) }
            init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = artwork.setSize(w, h)
            override fun onDraw(canvas: Canvas) = artwork.draw(canvas)
        }, FrameLayout.LayoutParams(-1, -1))
        screen = LinearLayout(this).also { it.orientation = LinearLayout.VERTICAL }
        root.addView(screen, FrameLayout.LayoutParams(-1, -1))
        val toolbar = LinearLayout(this).also { it.gravity = Gravity.CENTER_VERTICAL }
        rendererButton = control("Native", R.id.card_prototype_renderer) {
            switchRenderer(if (renderer == "native") "compose" else "native")
        }
        toggle = control("Auf / Zu", R.id.card_prototype_toggle) {
            card?.let { session.actions.emit(TodayAction.SelectTask(it.row.actionTarget.item)) }
        }
        advance = control("Schritt", R.id.card_prototype_advance) { advanceFirstStep() }
        timerProbe = control("Timerprobe", R.id.card_prototype_timer_probe) { probeTimer() }
        listOf(rendererButton, toggle, advance, timerProbe).forEach {
            toolbar.addView(it, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        screen.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        status = TextView(this).also {
            it.id = R.id.card_prototype_state
            it.textSize = 10f
            it.setSingleLine(true)
            it.ellipsize = TextUtils.TruncateAt.END
            it.setTextColor(palette.ink2)
            it.text = "Testdaten werden geladen …"
            it.setPadding(dp(14), 0, dp(14), 0)
        }
        screen.addView(status, LinearLayout.LayoutParams(-1, dp(20)))
        header = HeaderView(this) { session.actions.emit(TodayAction.AddTask()) }
        screen.addView(header, LinearLayout.LayoutParams(-1,
            resources.getDimensionPixelSize(R.dimen.header_height)))
        scroll = ScrollView(this).also {
            it.id = R.id.card_prototype_scroll
            it.isFillViewport = true
            it.clipChildren = false
        }
        surface = FrameLayout(this).also {
            it.id = R.id.card_prototype_surface
            it.setPadding(dp(14), 0, dp(14), dp(14))
            it.clipChildren = false
        }
        scroll.addView(surface, FrameLayout.LayoutParams(-1, -2))
        scrollHost = EdgeAutoScroller.AndroidScrollHost(scroll)
        screen.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        FooterNavigationView.styleSystemBars(window, palette)
    }

    private fun control(label: String, id: Int, action: () -> Unit) = Button(this).also {
        it.id = id
        it.text = label
        it.isAllCaps = false
        it.setOnClickListener { action() }
    }

    fun currentState(): TodayScreenState = session.today.state().value

    fun switchRenderer(value: String) {
        val next = validRenderer(value)
        if (next == renderer) return
        // Cancel through the existing state owner before disposing a renderer mid-gesture.
        currentState().feature.reorder.movingStepId?.let {
            session.actions.emit(TodayAction.CancelReorder(it))
        }
        restoredScroll = scroll.scrollY
        renderer = next
        mountRenderer()
        render(currentState())
    }

    private fun mountRenderer() {
        clearGraphicsWait()
        compose?.disposeComposition()
        listHost?.disposeComposition()
        listHost = null
        toolbar = null
        surface.removeAllViews()
        val scrollingHeader = isList && renderer == "compose"
        header.visibility = if (scrollingHeader) View.GONE else View.VISIBLE
        if (!scrollingHeader)
            anchors.registerHead(header.rewardAnchor()) { _, colors -> header.playRewardGlint(colors) }
        if (isList) {
            // A LazyColumn needs the bounded viewport. Never put it in the legacy ScrollView.
            (surface.parent as? ViewGroup)?.removeView(surface)
            scroll.visibility = if (scrollingHeader) View.GONE else View.VISIBLE
            if (scrollingHeader) {
                surface.setPadding(0, 0, 0, 0)
                surface.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                screen.addView(surface, LinearLayout.LayoutParams(-1, 0, 1f))
            } else {
                surface.setPadding(dp(14), 0, dp(14), dp(14))
                surface.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                scroll.addView(surface, FrameLayout.LayoutParams(-1, -2))
            }
        }
        anchors.clearDynamic()
        native = null
        compose = null
        controls = null
        lastNativeDashboard = null
        rendererButton.text = if (renderer == "native") "Native" else "Compose"
        status.contentDescription = "card-prototype:loading"
        if (renderer == "native") {
            val rows = TodayOverviewView(this, session.actions, anchors)
            native = rows
            if (isList) {
                val column = LinearLayout(this).also { it.orientation = LinearLayout.VERTICAL }
                val tabs = TaskListControls(this, session.today.taskList::setControls)
                toolbar = tabs
                column.addView(tabs)
                column.addView(rows, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
                surface.addView(column, FrameLayout.LayoutParams(-1, -2))
            } else surface.addView(rows, FrameLayout.LayoutParams(-1, -2))
            controls = TodayDetailControls(this, session.actions)
        } else if (isList) {
            listHost = TodayComposeHostView(this, session.clock::today,
                { session.actions.emit(TodayAction.AddTask()) }, session.actions,
                session.management::dispatch, session.today.taskList::setControls, {}, anchors).also {
                it.id = R.id.today_compose_host
                surface.addView(it, FrameLayout.LayoutParams(-1, -1))
            }
        } else {
            compose = ComposeView(this).also { host ->
                host.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                host.setContent {
                    val value = card
                    TaskCardPrototype(value?.row, value?.detail, palette, session.actions,
                        Modifier.fillMaxWidth(), scrollHost, anchors)
                    if (value != null) SideEffect { publishAfterDraw(value) }
                }
                surface.addView(host, FrameLayout.LayoutParams(-1, -2))
            }
        }
    }

    private fun render(state: TodayScreenState) = cardPrototypeTrace("card.harness.render") {
        renderContent(state)
    }

    private fun renderContent(state: TodayScreenState) {
        val dashboard = state.today()
        val selected = dashboard.openTasks.firstOrNull { it.key() == dashboard.focus?.actionTarget?.item?.key() }
            ?: dashboard.openTasks.firstOrNull { it.row.taskId == session.taskId.value }
            ?: dashboard.openTasks.firstOrNull()
        if (!selectionApplied && !state.loading && selected != null) {
            selectionApplied = true
            if (intent.getBooleanExtra("expanded", true) && dashboard.focus == null) {
                session.actions.emit(TodayAction.SelectTask(selected.row.actionTarget.item))
                return
            }
        }
        header.bindOverview(session.clock.today(), palette, dashboard.xpProgress)
        val focus = dashboard.focus
        val detail = if (focus != null && focus.itemId() == selected?.row?.itemId)
            FocusCardUiModel(focus, state.feature.focus, palette, state.focusStepLimit,
                state.repetitionInput, state.feature.reorder, state.timers, true) else null
        toggle.isEnabled = selected != null
        advance.isEnabled = detail?.steps?.rows?.isNotEmpty() == true && state.runningActions.isEmpty()
        val duration = selected?.detail?.steps?.firstOrNull { it.durationSeconds > 0 && !it.done }
        val probe = duration?.let { state.timers.forStep(it.id) }
        val firstRest = activeFirstRest(state)
        timerProbe.isEnabled = firstRest != null || duration != null
        timerProbe.contentDescription = "card-prototype-timer:" +
            (if (firstRest != null) "rest-blocked" else probe?.state?.name?.lowercase() ?: "idle")
        val management = session.management.state().value
        val catalog = management.content.listCatalog
        val order = management.content.presentation.priorityOrder
        val value = selected?.let { Card(it.row, detail, fingerprint(state), ++generation) }
        card = value
        listHost?.let { host ->
            host.bind(state, palette, catalog, order, management.catalogLoading)
            if (value != null && !management.catalogLoading) publishAfterDraw(value)
        }
        native?.let { view ->
            if (isList) {
                toolbar?.bind(dashboard.scope, order, catalog.filter, palette,
                    { session.actions.emit(TodayAction.ChooseScope(it)) }, {})
                view.bind(dashboard, palette, catalog, dashboard.scope.priorityFor(order), session.management::dispatch)
            } else if (dashboard !== lastNativeDashboard) {
                lastNativeDashboard = dashboard
                view.bind(dashboard, palette)
            }
            controls!!.bind(dashboard, palette)
            view.bindDetails(selected?.row?.actionTarget?.item?.key(), detail, controls,
                scrollHost)
            if (value != null && (!isList || !management.catalogLoading)) publishAfterDraw(value)
        }
        if (!state.loading && value == null) {
            status.text = "Keine offene Testaufgabe · ${fingerprint(state)}"
            status.contentDescription = "card-prototype:$renderer:${session.scenario}:closed"
        }
        dialogs.render(!session.editor.state().value.content.open, palette)
        state.rewards.first()?.let { effect ->
            if (effect.id != activeReward) {
                activeReward = effect.id
                root.post {
                    if (!isDestroyed) rewardAnimator.play(effect, palette, topInset) {
                        activeReward = null
                        session.today.dispatch(TodayAction.AcknowledgeReward(effect.id))
                    }
                }
            }
        }
    }

    private fun publishAfterDraw(value: Card) {
        surface.doOnPreDraw {
            if (value.generation != card?.generation) return@doOnPreDraw
            if (reportedDrawn) publishReady(value) else awaitInitialGraphics(value)
        }
        surface.invalidate()
    }

    private fun publishReady(value: Card) {
        status.text = value.fingerprint
        status.contentDescription = "card-prototype:$renderer:${session.scenario}:" +
            if (value.detail == null) "closed" else "open"
        if (PresentationTrace.enabled()) PresentationTrace.emit("card-prototype", "rendered",
            status.contentDescription.toString())
        if (restoredScroll != 0) {
            scroll.scrollTo(0, restoredScroll)
            restoredScroll = 0
        }
    }

    /** First layout posts final grain binds; a later frame must see their applied current data. */
    private fun awaitInitialGraphics(value: Card) {
        clearGraphicsWait()
        val expectedRenderer = renderer
        val serial = graphicsWaitSerial
        // Run after Compose/native final-layout publications already queued by the first frame.
        surface.post {
            if (serial != graphicsWaitSerial || isDestroyed || reportedDrawn ||
                card?.generation != value.generation || renderer != expectedRenderer)
                return@post
            val listener = ViewTreeObserver.OnPreDrawListener {
                if (serial != graphicsWaitSerial) {
                    // A newer publication already owns the listener and timeout.
                } else if (isDestroyed || card?.generation != value.generation || renderer != expectedRenderer) {
                    clearGraphicsWait()
                } else if (!surface.isLayoutRequested && graphicsReady(root)) {
                    clearGraphicsWait()
                    publishReady(value)
                    reportedDrawn = true
                    reportFullyDrawn()
                }
                true
            }
            initialGraphics = listener
            surface.viewTreeObserver.addOnPreDrawListener(listener)
            graphicsTimeout = Runnable {
                if (serial == graphicsWaitSerial) {
                    clearGraphicsWait()
                    status.text = "Die Grafikdaten sind noch nicht vollständig angekommen."
                    status.contentDescription = "card-prototype:graphics-timeout"
                    PresentationTrace.emit("card-prototype", "graphics-timeout", expectedRenderer)
                }
            }.also { surface.postDelayed(it, 10_000) }
            surface.invalidate()
        }
    }

    private fun graphicsReady(view: View): Boolean {
        if (!view.isShown || view.width == 0 || view.height == 0) return true
        if (view is WoodGrainView && !view.isGeometryReady) return false
        return view !is ViewGroup || (0 until view.childCount).all { graphicsReady(view.getChildAt(it)) }
    }

    private fun clearGraphicsWait() {
        graphicsWaitSerial++
        initialGraphics?.let { if (surface.viewTreeObserver.isAlive) surface.viewTreeObserver.removeOnPreDrawListener(it) }
        initialGraphics = null
        graphicsTimeout?.let(surface::removeCallbacks)
        graphicsTimeout = null
    }

    private fun taskHeader(key: String): TaskHeaderActions? {
        val day = currentState().today()
        val target = day.execution(key, day.scope) ?: return null
        return TaskHeaderActions(this, target.row, day.focus?.actionTarget?.item?.key() == key, session.actions)
    }

    private fun advanceFirstStep() {
        val first = currentState().feature.focus.rows.firstOrNull() ?: return
        val timer = currentState().timers.forStep(first.id())
        if (timer != null && timer.kind == de.thonktank.autosecretary.timer.TimerSession.Kind.REST &&
            timer.state != de.thonktank.autosecretary.timer.TimerSession.State.FINISHED) return
        val action = when (first.action.kind) {
            StepExecutionUiAction.Kind.TOGGLE -> TodayAction.ToggleStep(first.id())
            StepExecutionUiAction.Kind.SUBMIT_REPETITION -> TodayAction.SubmitRepetition(first.id())
            StepExecutionUiAction.Kind.ADVANCE_PLANNED_REPETITIONS -> TodayAction.AdvanceStep(first.id())
            else -> return // The fixtures deliberately contain ordinary occurrences only.
        }
        session.actions.emit(action)
    }

    private fun activeFirstRest(state: TodayScreenState): de.thonktank.autosecretary.timer.TimerSession? {
        val first = state.feature.focus.rows.firstOrNull() ?: return null
        return state.timers.sessions.firstOrNull { it.stepId == first.id() && it.activeRest() }
    }

    /** Real timer warmup: first skip a seeded set rest, then probe duration capability. */
    private fun probeTimer() {
        val state = currentState()
        activeFirstRest(state)?.let {
            session.actions.emit(TodayAction.ResetTimer(it.id))
            return
        }
        val duration = state.today().openTasks.firstOrNull()?.detail?.steps
            ?.firstOrNull { it.durationSeconds > 0 && !it.done } ?: return
        val timer = state.timers.forStep(duration.id)
        session.actions.emit(if (timer == null)
            TodayAction.StartDurationTimer(duration.id, duration.title, duration.durationSeconds)
        else TodayAction.ResetTimer(timer.id))
    }

    private fun requestTimerPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("renderer", renderer)
        outState.putBoolean("selectionApplied", selectionApplied)
        outState.putInt("cardScroll", scroll.scrollY)
        dialogs.saveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        clearGraphicsWait()
        dialogs.dismiss()
        rewardAnimator.dispose()
        taskEditor.dispose()
        compose?.disposeComposition()
        listHost?.disposeComposition()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    companion object {
        private fun validRenderer(value: String): String {
            require(value == "native" || value == "compose") { "Unknown card renderer: $value" }
            return value
        }

        /** Changes only after committed projected data changes, never on a timer tick or busy flag. */
        fun fingerprint(state: TodayScreenState): String = buildString {
            append("xp=").append(state.today().xpProgress.total)
            for (task in state.today().openTasks) {
                append('|').append(task.row.itemId).append(':').append(task.row.title)
                for (step in task.detail.steps) {
                    append(';').append(step.id).append(':').append(step.title).append(':')
                    append(step.done).append(':').append(step.earnedXp).append(':').append(step.note)
                    append(':').append(step.repetitionProgress?.repetitions)
                }
            }
        }
    }
}
