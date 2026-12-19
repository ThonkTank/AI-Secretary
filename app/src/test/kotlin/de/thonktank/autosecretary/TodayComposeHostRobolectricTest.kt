package de.thonktank.autosecretary

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.data.preferences.FocusStepLimit
import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.timer.TimerManager
import de.thonktank.autosecretary.timer.TimerSession
import de.thonktank.autosecretary.timer.TimerSessionStore
import de.thonktank.autosecretary.timer.TimerClock
import de.thonktank.autosecretary.timer.TimerScheduler
import de.thonktank.autosecretary.timer.TimerNotificationPublisher
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.presentation.today.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.util.function.BiConsumer
import java.util.function.Consumer

/** Real host and shared card, without a second UI state owner or a database fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-mdpi")
// The shared toolbar now also renders a vector icon on every host bind.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayComposeHostRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
    private val anchors = RewardAnchorRegistry()
    private val actions = mutableListOf<TodayAction>()
    private val catalogActions = mutableListOf<TaskManagementAction>()
    private val visibleProperty = "robolectric.areWindowsMarkedVisible"
    private var previousVisibility: String? = null

    @Before fun makeWindowsVisible() {
        previousVisibility = System.getProperty(visibleProperty)
        System.setProperty(visibleProperty, "true")
    }

    @After fun restoreWindowVisibility() {
        if (previousVisibility == null) System.clearProperty(visibleProperty)
        else System.setProperty(visibleProperty, previousVisibility!!)
    }

    @Test fun lazyCatalogReachesTheLastOf1200RowsAndRestoresItsOwnScope() {
        val date = LocalDate.of(2026, 12, 8)
        val placements = (0 until 1200).map { index ->
            val definition = TaskDefinition.basic("Aufgabe $index", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, emptyList())
            val task = Task.create(TaskId.of("task-$index"), definition, date.plusDays(1), index.toLong())
            catalogItem(task, TaskSlot.MORNING)
        }
        val catalog = TaskListCatalog(TaskCatalog(placements), TaskListFilter.defaults())
        val empty = TodayUiModel.empty()
        withHost { host ->
            bind(host, empty, catalog, all = true, priorityOrder = false)
            row("template:task-0|MORNING").assertIsDisplayed()
            row("template:task-1199|MORNING").assertDoesNotExist()
            // Index 0 is the existing controls; the last template is item 1200.
            compose.onNodeWithTag("today:list").performScrollToIndex(1200)
            row("template:task-1199|MORNING").assertIsDisplayed()
            row("template:task-0|MORNING").assertDoesNotExist()

            bind(host, empty, catalog, all = false, priorityOrder = false)
            compose.onNodeWithText(host.context.getString(R.string.today_no_open_work)).assertIsDisplayed()
            row("template:task-1199|MORNING").assertDoesNotExist()

            bind(host, empty, catalog, all = true, priorityOrder = false)
            row("template:task-1199|MORNING").assertIsDisplayed()
            row("template:task-0|MORNING").assertDoesNotExist()

            // Leaving the task list for another destination disposes its transient UI,
            // not the saved scroll anchor of this scope.
            compose.runOnUiThread { host.closeTransientState() }
            compose.waitForIdle()
            compose.onNodeWithTag("today:list").assertDoesNotExist()
            bind(host, empty, catalog, all = true, priorityOrder = false)
            row("template:task-1199|MORNING").assertIsDisplayed()
        }
    }

    @Test fun listToolbarUsesAuthoritativeScopeAndPreservesFilterOnTodaySelection() {
        val filter = TaskListFilter.defaults().withQuery("Test").withStatus(TaskListFilter.Status.ARCHIVED)
        val catalog = TaskListCatalog(TaskCatalog(emptyList()), filter)
        val changes = mutableListOf<Pair<TaskListFilter, Boolean?>>()
        val navigation = mutableListOf<NavigationDestination>()
        val sequence = mutableListOf<String>()
        val apply = BiConsumer<TaskListFilter, Boolean?> { next, order ->
            changes.add(next to order)
            sequence.add("filter")
        }
        val navigate = Consumer<NavigationDestination> { destination ->
            navigation.add(destination)
            sequence.add("navigation")
        }
        withHost { host ->
            val today = compose.onNodeWithTag("today:scope:today")
            val all = compose.onNodeWithTag("${host.context.packageName}:id/navigation_all_tasks")
            bind(host, TodayUiModel.empty(), catalog, all = true, listActions = apply, navigate = navigate, priorityOrder = false)
            all.assertIsOn()
            today.assertIsOff()
            // Label, checked state and the single click action belong to one unmerged node.
            compose.onNodeWithTag("today:scope:today", useUnmergedTree = true)
                .assertTextEquals(host.context.getString(R.string.task_list_today))
                .assertIsOff().assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            compose.onNodeWithTag("${host.context.packageName}:id/navigation_all_tasks", useUnmergedTree = true)
                .assertTextEquals(host.context.getString(R.string.task_list_all))
                .assertIsOn().assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            for (tag in listOf("today:scope:today", "${host.context.packageName}:id/navigation_all_tasks")) {
                val config = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config
                assertTrue(config.contains(SemanticsActions.OnClick))
                assertTrue(!config.contains(SemanticsActions.CustomActions) ||
                    config[SemanticsActions.CustomActions].isEmpty())
            }
            compose.onNodeWithText(host.context.getString(R.string.journal_filter_active)).assertIsDisplayed()
            all.performClick()
            compose.runOnIdle { assertTrue(sequence.isEmpty()) }
            today.performClick()
            compose.runOnIdle {
                assertEquals(listOf("filter", "navigation"), sequence)
                assertEquals(listOf(filter.withStatus(TaskListFilter.Status.ACTIVE) to false), changes)
                assertEquals(listOf(NavigationDestination.TODAY), navigation)
            }
            all.assertIsOn() // navigation request is not an optimistic scope change.
            bind(host, TodayUiModel.empty(), TaskListCatalog.empty(), all = false,
                listActions = apply, navigate = navigate, priorityOrder = false)
            today.assertIsOn()
            all.assertIsOff()
            compose.onNodeWithText(host.context.getString(R.string.task_list_filter)).assertIsDisplayed()
            all.performClick()
            compose.runOnIdle {
                assertEquals(1, changes.size)
                assertEquals(listOf(NavigationDestination.TODAY, NavigationDestination.ALL_TASKS), navigation)
            }
            // The selected Today control still has a meaningful status-repair action.
            bind(host, TodayUiModel.empty(), catalog, all = false, listActions = apply, navigate = navigate, priorityOrder = false)
            today.assertIsOn().assertHasClickAction().performClick()
            compose.runOnIdle {
                assertEquals(listOf("filter", "navigation", "navigation", "filter"), sequence)
                assertEquals(listOf(filter.withStatus(TaskListFilter.Status.ACTIVE) to false,
                    filter.withStatus(TaskListFilter.Status.ACTIVE) to false), changes)
                assertEquals(listOf(NavigationDestination.TODAY, NavigationDestination.ALL_TASKS), navigation)
            }
        }
    }

    // History renders the same Android vector drawables as the hidden group.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun historyDisclosesOnlyVisibleRowsAndUndoesTheExactOccurrence() {
        val history = (0 until 100).map { index ->
            if (index == 99) CompletedTaskUiModel.endedForToday("run-$index", "Gleicher Titel", 8, true)
            else CompletedTaskUiModel.of("run-$index", "Gleicher Titel", 8, index != 0)
        }
        fun model(entries: List<CompletedTaskUiModel>) =
            TodayUiModel(XpProgress(0), null, emptyList(), entries)
        val catalog = TaskListCatalog.empty()
        val list = compose.onNodeWithTag("today:list")
        val toggle = compose.onNodeWithTag("today:history")
        withHost { host ->
            bind(host, model(history), catalog, all = false)
            toggle.assertIsDisplayed().assertIsNotSelected()
            row("history:run-0").assertDoesNotExist()
            toggle.performClick()
            toggle.assertIsSelected()
            row("history:run-0").assertIsDisplayed()
            compose.onNodeWithTag("today:history:undo:run-0").assertDoesNotExist()
            row("history:run-99").assertDoesNotExist()
            // Controls, empty state and header precede the individually keyed history rows.
            list.performScrollToIndex(102)
            row("history:run-99").assertIsDisplayed()
            row("history:run-0").assertDoesNotExist()
            compose.onNodeWithText(host.context.getString(R.string.today_ended_row, "Gleicher Titel"))
                .assertIsDisplayed()
            val undo = compose.onNodeWithTag("today:history:undo:run-99")
            undo.assertContentDescriptionEquals(host.context.getString(R.string.content_undo_task,
                "Gleicher Titel", 8)).performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.UNDO_OCCURRENCE, actions.single().kind)
                assertEquals("run-99", actions.single().id)
            }
            // No speculative removal: the authoritative model decides when Undo has taken effect.
            row("history:run-99").assertIsDisplayed()
            bind(host, model(history.dropLast(1)), catalog, all = false)
            row("history:run-99").assertDoesNotExist()
            list.performScrollToIndex(2)
            toggle.assertIsSelected()
            row("history:run-0").assertIsDisplayed()
            toggle.performClick()
            toggle.assertIsNotSelected()
            row("history:run-0").assertDoesNotExist()
            compose.runOnIdle { assertEquals(1, actions.size) }
        }
    }

    @Test fun normalCardOnlyOpensAfterTheAuthoritativeSelectionIsPublished() {
        val focus = FocusTaskFixtures.task("task", "Morgenroutine")
            .occurrence("execution")
            .steps(listOf(FocusTaskFixtures.simpleStep("step", "Messschritt", false))).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        withHost { host ->
            bind(host, model, TaskListCatalog.empty(), all = false)
            row("OCCURRENCE:execution").assertIsDisplayed()
            compose.onNodeWithText("Messschritt").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task-header")
                .performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
            compose.runOnIdle {
                assertEquals(1, actions.size)
                assertEquals(TodayAction.Kind.SELECT_TASK, actions.single().kind)
                assertEquals("OCCURRENCE:execution", actions.single().target.item.key())
            }
            compose.onNodeWithText("Messschritt").assertDoesNotExist()

            bind(host, model.select("OCCURRENCE:execution"), TaskListCatalog.empty(), all = false)
            compose.onNodeWithText("Messschritt").assertIsDisplayed()
            bind(host, model, TaskListCatalog.empty(), all = false)
            compose.onNodeWithText("Messschritt").assertDoesNotExist()
        }
    }

    @Test fun acceptedHeaderSwipeWaitsForAuthoritativeRemovalAndMovesTheVisibleNeighbour() {
        val a = FocusTaskFixtures.task("task-a", "Gleicher Titel").occurrence("run-a").build()
        val b = FocusTaskFixtures.task("task-b", "Gleicher Titel").occurrence("run-b").build()
        val first = FocusTaskFixtures.timeline(a, "", 1L)
        val second = FocusTaskFixtures.timeline(b, "", 2L)
        val openA = TodayUiModel.OpenTask(first, a)
        val openB = TodayUiModel.OpenTask(second, b)
        fun model(includeFirst: Boolean) = TodayUiModel(XpProgress(0), null,
            if (includeFirst) listOf(TimelineItemUiModel.task(first), TimelineItemUiModel.task(second))
            else listOf(TimelineItemUiModel.task(second)), emptyList(), emptyList(),
            if (includeFirst) listOf(openA, openB) else listOf(openB), emptyList())
        val original = model(true)
        val source = "OCCURRENCE:run-a"
        val neighbour = "OCCURRENCE:run-b"
        val events = mutableListOf<PresentationTrace.Event>()
        val trace = PresentationTrace.subscribe { event ->
            if (event.owner == "prototype-removal") events.add(event)
        }
        try {
            withHost { host ->
                bind(host, original, TaskListCatalog.empty(), all = false)
                row(source).assertIsDisplayed()
                row(neighbour).assertIsDisplayed()
                val before = row(neighbour).fetchSemanticsNode().boundsInRoot.top
                compose.runOnIdle {
                    assertTrue("Exit probe requires animations", android.animation.ValueAnimator.areAnimatorsEnabled())
                    val frame = android.graphics.Bitmap.createBitmap(host.width, host.height,
                        android.graphics.Bitmap.Config.ARGB_8888)
                    try { host.draw(android.graphics.Canvas(frame)) }
                    finally { frame.recycle() }
                }
                val header = compose.onNode(hasTestTag("prototype:task-header") and
                    hasAnyAncestor(hasTestTag("today:row:$source")), useUnmergedTree = true)
                header.performTouchInput { swipeRight() }
                compose.waitForIdle()
                compose.runOnIdle {
                    assertEquals(1, actions.size)
                    assertEquals(TodayAction.Kind.COLLECT_READY, actions.single().kind)
                    assertEquals("run-a", actions.single().id)
                    assertTrue(catalogActions.isEmpty())
                    assertTrue("No removal before authoritative read", events.none { it.kind == "exit-start" })
                }
                // A still-present authoritative snapshot is not a successful removal.
                bind(host, original, TaskListCatalog.empty(), all = false)
                row(source).assertIsDisplayed()
                row(neighbour).assertIsDisplayed()
                compose.runOnIdle {
                    assertTrue(events.none { it.kind == "exit-start" || it.kind == "shift" })
                }

                bind(host, model(false), TaskListCatalog.empty(), all = false)
                row(source).assertDoesNotExist()
                row(neighbour).assertIsDisplayed()
                compose.runOnIdle {
                    assertEquals("Accepted removed execution needs its own exit",
                        listOf(source), events.filter { it.kind == "exit-start" }.map { it.detail })
                    assertTrue("The retained execution must animate its placement",
                        events.any { it.kind == "shift" && it.detail == neighbour })
                    assertEquals("No duplicate write after read", 1, actions.size)
                }
                // Advance only the decorative animation after the synchronous read.
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                compose.waitForIdle()
                assertTrue("Retained row occupies the freed space",
                    row(neighbour).fetchSemanticsNode().boundsInRoot.top < before)
                compose.runOnIdle {
                    assertEquals(listOf(source), events.filter { it.kind == "exit-end" }.map { it.detail })
                }
            }
        } finally { trace.close() }
    }

    @Test fun acceptedHeaderSwipeCannotExitAfterRejectOrScopeChange() {
        val task = FocusTaskFixtures.task("task-a", "Aufgabe").occurrence("run-a").build()
        val timeline = FocusTaskFixtures.timeline(task, "", 1L)
        val original = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, task)), emptyList())
        val source = "OCCURRENCE:run-a"
        for (reject in listOf(true, false)) {
            val events = mutableListOf<PresentationTrace.Event>()
            val trace = PresentationTrace.subscribe { event ->
                if (event.owner == "prototype-removal") events.add(event)
            }
            try {
                withHost { host ->
                    bind(host, original, TaskListCatalog.empty(), all = false)
                    compose.runOnIdle {
                        actions.clear()
                        val frame = android.graphics.Bitmap.createBitmap(host.width, host.height,
                            android.graphics.Bitmap.Config.ARGB_8888)
                        try { host.draw(android.graphics.Canvas(frame)) } finally { frame.recycle() }
                    }
                    compose.onNode(hasTestTag("prototype:task-header") and
                        hasAnyAncestor(hasTestTag("today:row:$source")), useUnmergedTree = true)
                        .performTouchInput { swipeRight() }
                    compose.waitForIdle()
                    compose.runOnIdle {
                        assertEquals(listOf("run-a"), actions.map { it.id })
                        assertEquals(TodayAction.Kind.COLLECT_READY, actions.single().kind)
                        assertTrue(events.none { it.kind == "exit-start" })
                    }
                    if (reject) {
                        compose.runOnUiThread { host.rejectPendingDrop() }
                        compose.waitForIdle()
                    } else {
                        bind(host, original, TaskListCatalog.empty(), all = true)
                        bind(host, original, TaskListCatalog.empty(), all = false)
                    }
                    row(source).assertIsDisplayed()
                    // A later unrelated read can remove the same key, but it no
                    // longer acknowledges the invalidated decorative gesture.
                    bind(host, TodayUiModel.empty(), TaskListCatalog.empty(), all = false)
                    row(source).assertDoesNotExist()
                    compose.runOnIdle {
                        assertEquals(1, actions.size)
                        assertTrue(events.none { it.kind == "exit-start" || it.kind == "shift" })
                    }
                }
            } finally { trace.close() }
        }
    }

    @Test fun acceptedHeaderSwipeDoesNotSurviveLazyDetachmentOrHostRecreation() {
        val tasks = (0 until 40).map { index ->
            FocusTaskFixtures.task("task-$index", "Aufgabe $index").occurrence("run-$index").build()
        }
        val timeline = tasks.mapIndexed { index, task ->
            FocusTaskFixtures.timeline(task, "", index.toLong())
        }
        val open = tasks.mapIndexed { index, task -> TodayUiModel.OpenTask(timeline[index], task) }
        fun model(includeFirst: Boolean): TodayUiModel {
            val start = if (includeFirst) 0 else 1
            return TodayUiModel(XpProgress(0), null, timeline.drop(start).map { TimelineItemUiModel.task(it) },
                emptyList(), emptyList(), open.drop(start), emptyList())
        }
        val original = model(true)
        val removed = model(false)
        val source = "OCCURRENCE:run-0"
        val events = mutableListOf<PresentationTrace.Event>()
        val trace = PresentationTrace.subscribe { event ->
            if (event.owner == "prototype-removal") events.add(event)
        }
        try {
            withHost { host ->
                fun show(model: TodayUiModel) = bind(host, model, TaskListCatalog.empty(), all = false)
                fun swipe(expectedCount: Int) {
                    row(source).assertIsDisplayed()
                    compose.runOnIdle {
                        assertTrue(android.animation.ValueAnimator.areAnimatorsEnabled())
                        val frame = android.graphics.Bitmap.createBitmap(host.width, host.height,
                            android.graphics.Bitmap.Config.ARGB_8888)
                        try { host.draw(android.graphics.Canvas(frame)) } finally { frame.recycle() }
                    }
                    compose.onNode(hasTestTag("prototype:task-header") and
                        hasAnyAncestor(hasTestTag("today:row:$source")), useUnmergedTree = true)
                        .performTouchInput { swipeRight() }
                    compose.waitForIdle()
                    compose.runOnIdle {
                        assertEquals(expectedCount, actions.size)
                        assertTrue(actions.all { it.kind == TodayAction.Kind.COLLECT_READY && it.id == "run-0" })
                        assertTrue(catalogActions.isEmpty())
                        assertTrue(events.none { it.kind == "exit-start" || it.kind == "capture-failed" })
                    }
                }
                fun assertNoOldExit(expectedCount: Int) {
                    compose.runOnIdle {
                        assertEquals(expectedCount, actions.size)
                        assertTrue(events.none { it.kind == "exit-start" || it.kind == "shift" })
                    }
                }

                show(original)
                swipe(1)
                // No authoritative removal: only the LazyItem leaves composition.
                compose.onNodeWithTag("today:list").performScrollToIndex(40)
                row("OCCURRENCE:run-39").assertIsDisplayed()
                row(source).assertDoesNotExist()
                assertNoOldExit(1)
                compose.onNodeWithTag("today:list").performScrollToIndex(0)
                row(source).assertIsDisplayed()
                assertNoOldExit(1)
                // A later read must not animate the remounted card with the old gesture.
                show(removed)
                row(source).assertDoesNotExist()
                assertNoOldExit(1)

                show(original)
                compose.onNodeWithTag("today:list").performScrollToIndex(0)
                swipe(2)
                compose.runOnUiThread { host.closeTransientState() }
                compose.waitForIdle()
                compose.onNodeWithTag("today:list").assertDoesNotExist()
                show(original)
                compose.onNodeWithTag("today:list").performScrollToIndex(0)
                row(source).assertIsDisplayed()
                show(removed)
                row(source).assertDoesNotExist()
                assertNoOldExit(2)

                // Positive control: the same execution can receive a new gesture and exit.
                show(original)
                compose.onNodeWithTag("today:list").performScrollToIndex(0)
                swipe(3)
                show(removed)
                row(source).assertDoesNotExist()
                compose.runOnIdle {
                    assertEquals(listOf(source), events.filter { it.kind == "exit-start" }.map { it.detail })
                    assertEquals(3, actions.size)
                }
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                compose.waitForIdle()
                compose.runOnIdle {
                    assertEquals(listOf(source), events.filter { it.kind == "exit-end" }.map { it.detail })
                    assertEquals(3, actions.size)
                }
            }
        } finally { trace.close() }
    }

    @Test fun conditionTaskKeepsItsOwnIdentityAndVesselWithoutOccurrenceGestures() {
        val normal = FocusTaskFixtures.task("condition", "Bedingung").terminal(true).build()
        val target = TaskActionTarget.of("condition", TodayItemTarget.task("condition"),
            "Bedingung", TaskSlot.MORNING, false, true)
        val focus = FocusTaskUiModel.builder(target).reward(normal.reward, normal.vessel).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        val key = "TASK:condition"
        val catalog = TaskListCatalog.empty()
        withHost { host ->
            assertTrue("A condition TASK must not force a renderer switch",
                TodayComposeHostView.supports(
                    TodayScreenStateFixtures.today(model, FocusStepLimit.AUTO, TimerManager.Snapshot.empty()), false))
            assertTrue(TodayListRows.supports(model, true))
            bind(host, model, catalog, all = false)
            row(key).assertIsDisplayed()
            fun assertNoHeaderSwipes() {
                val config = compose.onNodeWithTag("prototype:task-header")
                    .fetchSemanticsNode().config
                assertTrue(!config.contains(SemanticsActions.CustomActions) ||
                    config[SemanticsActions.CustomActions].isEmpty())
            }
            assertNoHeaderSwipes()
            compose.onNodeWithTag("prototype:task-header").performTouchInput { swipeLeft() }
            compose.onNodeWithTag("prototype:task-header").performTouchInput { swipeRight() }
            compose.runOnIdle { assertTrue(actions.isEmpty()) }
            compose.onNodeWithTag("prototype:vessel").performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.REQUEST_CLOSE, actions.single().kind)
                assertEquals("condition", actions.single().id)
                actions.clear()
            }
            compose.onNodeWithTag("prototype:task-header").performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.SELECT_TASK, actions.single().kind)
                assertEquals(key, actions.single().target.item.key())
                actions.clear()
            }
            val selected = model.select(key)
            assertNotNull(selected.focus)
            bind(host, selected, catalog, all = false)
            assertNoHeaderSwipes()
            compose.onNodeWithTag("prototype:task:add-step").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task-menu").performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.OPEN_TASK_MENU, actions.single().kind)
                assertEquals(key, actions.single().target.item.key())
                actions.clear()
            }
            bind(host, selected, catalog, all = true)
            row(key).assertIsDisplayed()
            assertNoHeaderSwipes()
            compose.onNodeWithTag("prototype:task:add-step").assertDoesNotExist()
            compose.onNodeWithTag("prototype:vessel").performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.REQUEST_CLOSE, actions.single().kind)
                assertEquals("condition", actions.single().id)
            }
        }
    }

    @Test fun flowSheetKeepsCandidateAndRunActionsWithoutChangingRenderer() {
        val target = TaskActionTarget.of("laundry", TodayItemTarget.flowTaskSheet("laundry-sheet"),
            "Wäsche", TaskSlot.MORNING, true, false)
        val reward = RewardBreakdown.fromStage(10, 0)
        val vessel = XpVesselUiModel.of(reward, 0, 1, false,
            RewardTextFormatter(java.util.Locale.GERMANY))
        val catalog = TaskListCatalog.empty()
        val key = target.item.key()
        fun step(id: String, action: StepExecutionUiAction) =
            FocusStepUiModel.executable(id, "Wäsche", "", "", false, action, null, reward, 0)
        fun model(steps: List<FocusStepUiModel>, chains: List<FlowChainUiModel> = emptyList()): TodayUiModel {
            val focus = FocusTaskUiModel.builder(target).steps(steps, steps.size)
                .allowBulkComplete(false).chains(chains).reward(reward, vessel).build()
            val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
            return TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
                emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        }
        val candidate = step("candidate-1", StepExecutionUiAction.startFlowCandidate("candidate-1"))
        val delayed = step("candidate-2", StepExecutionUiAction.startFlowCandidateWithDelay("candidate-2", 60_000L))
        val ready = FlowChainFixtures.chain("ready-run", "Wäsche", FlowChainUiModel.Mode.READY, 4_000_000L)
        val readyStep = step(ready.runId, StepExecutionUiAction.collectFlow(ready.runId))
        val single = model(listOf(candidate))
        withHost { host ->
            val start = host.context.getString(R.string.swipe_start_flow)
            val open = host.context.getString(R.string.swipe_open_steps)
            val collect = host.context.getString(R.string.swipe_collect)
            val tomorrow = host.context.getString(R.string.swipe_tomorrow)
            fun headerActions() = compose.onNodeWithTag("prototype:task-header")
                .fetchSemanticsNode().config[SemanticsActions.CustomActions]
            fun headerAction(label: String) {
                val action = headerActions().single { it.label == label }
                compose.runOnIdle { assertTrue(action.action()) }
            }
            fun expect(kind: TodayAction.Kind, id: String) {
                compose.runOnIdle {
                    assertEquals(1, actions.size)
                    assertEquals(kind, actions.single().kind)
                    assertEquals(id, actions.single().id)
                    actions.clear()
                }
            }

            assertTrue("A flow sheet must not force a renderer switch",
                TodayComposeHostView.supports(TodayScreenStateFixtures.today(
                    single, FocusStepLimit.AUTO, TimerManager.Snapshot.empty()), false))
            assertTrue(TodayListRows.supports(single, true))
            bind(host, single, catalog, all = false)
            row(key).assertIsDisplayed()
            assertEquals(setOf(start, tomorrow), headerActions().map { it.label }.toSet())
            headerAction(start)
            expect(TodayAction.Kind.START_FLOW_CANDIDATE, "candidate-1")
            compose.onNodeWithTag("prototype:vessel").performClick()
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.SELECT_TASK, actions.single().kind)
                assertEquals(key, actions.single().target.item.key())
                actions.clear()
            }

            bind(host, model(listOf(delayed)), catalog, all = false)
            headerAction(start)
            compose.runOnIdle {
                val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
                assertNotNull(dialog)
                assertTrue(dialog.isShowing)
                dialog.cancel()
                assertTrue(actions.isEmpty())
            }

            val multiple = model(listOf(candidate, delayed))
            bind(host, multiple, catalog, all = false)
            assertEquals(setOf(open, tomorrow), headerActions().map { it.label }.toSet())
            headerAction(open)
            compose.runOnIdle {
                assertEquals(TodayAction.Kind.SELECT_TASK, actions.single().kind)
                assertEquals(key, actions.single().target.item.key())
                actions.clear()
            }
            bind(host, multiple.select(key), catalog, all = false)
            assertEquals(listOf(tomorrow), headerActions().map { it.label })
            compose.onNodeWithTag("prototype:vessel").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task:add-step").assertDoesNotExist()

            // A READY chain already represented by its step must not create a
            // second choice. A chain without that row still offers collection.
            for (steps in listOf(listOf(readyStep), emptyList())) {
                bind(host, model(steps, listOf(ready)), catalog, all = true)
                row(key).assertIsDisplayed()
                assertEquals(setOf(collect, tomorrow), headerActions().map { it.label }.toSet())
                headerAction(collect)
                expect(TodayAction.Kind.COLLECT_FLOW, ready.runId)
            }
        }
    }

    @Test fun standaloneFocusAndInlineFocusUseTheSameExecutionIdentity() {
        val focus = FocusTaskFixtures.task("task", "Gleicher Titel").occurrence("selected-run")
            .steps(listOf(FocusTaskFixtures.simpleStep("selected-step", "Ausgewählter Schritt", false))).build()
        val other = FocusTaskFixtures.task("task", "Gleicher Titel").occurrence("other-run")
            .steps(listOf(FocusTaskFixtures.simpleStep("other-step", "Anderer Schritt", false))).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val otherTimeline = FocusTaskFixtures.timeline(other, "", 2L)
        val key = focus.actionTarget.item.key()
        val catalog = TaskListCatalog.empty()
        val standalone = TodayUiModel(XpProgress(0), focus, emptyList(), emptyList())
        val inline = TodayUiModel(XpProgress(0), focus, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        val unrelated = TodayUiModel(XpProgress(0), focus, listOf(TimelineItemUiModel.task(otherTimeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(otherTimeline, other)), emptyList())
        val otherScope = TodayUiModel(XpProgress(0), focus, emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(otherTimeline, other)))

        withHost { host ->
            fun assertMenuTarget() {
                compose.onNodeWithTag("prototype:task-menu").performClick()
                compose.runOnIdle {
                    assertEquals(1, actions.size)
                    assertEquals(TodayAction.Kind.OPEN_TASK_MENU, actions.single().kind)
                    assertEquals(key, actions.single().target.item.key())
                    actions.clear()
                }
            }
            assertTrue("A legitimate standalone focus must not force a renderer switch",
                TodayComposeHostView.supports(TodayScreenStateFixtures.today(
                    standalone, FocusStepLimit.AUTO, TimerManager.Snapshot.empty()), false))
            assertTrue(TodayListRows.supports(standalone, true))
            bind(host, standalone, catalog, all = false)
            row("focus:$key").assertIsDisplayed()
            row(key).assertDoesNotExist()
            compose.onNodeWithText("Ausgewählter Schritt").assertIsDisplayed()
            assertMenuTarget()

            bind(host, inline, catalog, all = false)
            row(key).assertIsDisplayed()
            row("focus:$key").assertDoesNotExist()
            compose.onNodeWithText("Ausgewählter Schritt").assertIsDisplayed()
            assertMenuTarget()

            val filtered = TaskListCatalog(TaskCatalog(emptyList()), TaskListFilter.defaults().withQuery("kein Treffer"))
            bind(host, inline, filtered, all = false)
            row(key).assertDoesNotExist()
            row("focus:$key").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task-menu").assertDoesNotExist()

            // The same title/task id is not a matching execution. A nonempty
            // execution list also prevents a standalone card in the other scope.
            for (model in listOf(unrelated, otherScope)) {
                for (all in listOf(false, true)) {
                    assertTrue(TodayListRows.supports(model, all))
                    bind(host, model, catalog, all)
                    row("focus:$key").assertDoesNotExist()
                    compose.onNodeWithText("Ausgewählter Schritt").assertDoesNotExist()
                    compose.onNodeWithTag("prototype:task-menu").assertDoesNotExist()
                    compose.runOnIdle { assertTrue(actions.isEmpty()) }
                }
            }
        }
    }

    @Test fun standaloneFocusUsesOriginalRewardAndActionTargets() {
        val open = FocusTaskFixtures.task("task", "Routine").occurrence("run")
            .steps(listOf(FocusTaskFixtures.simpleStep("step", "Offen", false))).allowDefer(true).build()
        val ready = FocusTaskFixtures.task("task", "Routine").occurrence("run")
            .steps(listOf(FocusTaskFixtures.simpleStep("step", "Fertig", true))).harvestReady(true).build()
        val noSteps = FocusTaskFixtures.task("task", "Einzelaufgabe").occurrence("run").build()
        val condition = FocusTaskUiModel.builder(TaskActionTarget.of("condition",
            TodayItemTarget.task("condition"), "Bedingung", TaskSlot.MORNING, false, true))
            .reward(noSteps.reward, noSteps.vessel).build()
        withHost { host ->
            fun show(task: FocusTaskUiModel) = bind(host,
                TodayUiModel(XpProgress(0), task, emptyList(), emptyList()), TaskListCatalog.empty(), false)
            fun expect(tag: String, kind: TodayAction.Kind, id: String) {
                compose.onNodeWithTag(tag).performClick()
                compose.runOnIdle {
                    assertEquals(1, actions.size)
                    assertEquals(kind, actions.single().kind)
                    assertEquals(id, actions.single().id)
                    actions.clear()
                }
            }
            show(open)
            compose.onNodeWithTag("prototype:vessel").assertIsNotEnabled()
            expect("prototype:task:complete-rest", TodayAction.Kind.COMPLETE_REMAINING, "run")
            expect("prototype:task:later", TodayAction.Kind.DEFER, "run")
            expect("prototype:task:add-step", TodayAction.Kind.CREATE_STEP, "run")
            show(ready)
            compose.onNodeWithTag("prototype:vessel").assertIsEnabled()
            compose.runOnIdle { assertNotNull(anchors.find(RewardAnchorKey(RewardAnchorKey.Kind.VESSEL, "run"))) }
            expect("prototype:vessel", TodayAction.Kind.HARVEST, "run")
            show(noSteps)
            compose.runOnIdle { assertNotNull(anchors.find(RewardAnchorKey(RewardAnchorKey.Kind.OCCURRENCE, "run"))) }
            expect("prototype:focus-dew", TodayAction.Kind.COMPLETE_OCCURRENCE, "run")
            show(condition)
            compose.onNodeWithTag("prototype:task:add-step").assertDoesNotExist()
            compose.runOnIdle { assertNotNull(anchors.find(RewardAnchorKey(RewardAnchorKey.Kind.TASK, "condition"))) }
            expect("prototype:focus-dew", TodayAction.Kind.REQUEST_CLOSE, "condition")
        }
    }

    @Test fun standaloneFocusAnchorWaitsForBothInitialReads() {
        val focus = FocusTaskFixtures.task("selected", "Fokus").occurrence("focus-run")
            .steps((0 until 24).map { FocusTaskFixtures.simpleStep("step-$it", "Schritt $it", false) }).build()
        val model = TodayUiModel(XpProgress(0), focus, emptyList(), emptyList())
        val placements = (0 until 40).map { index ->
            val definition = TaskDefinition.basic("Aufgabe $index", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, emptyList())
            val task = Task.create(TaskId.of("catalog-$index"), definition, LocalDate.of(2026, 12, 9), index.toLong())
            catalogItem(task, TaskSlot.MORNING)
        }
        val filter = TaskListFilter.defaults().withQuery("Aufgabe")
        val catalog = TaskListCatalog(TaskCatalog(placements), filter)
        val placeholder = TaskListCatalog(TaskCatalog(emptyList()), filter)
        val focusKey = "focus:" + focus.actionTarget.item.key()
        withHost { host ->
            bind(host, model, catalog, all = true, priorityOrder = false)
            compose.onNodeWithTag("today:list").performScrollToIndex(41)
            row(focusKey).assertIsDisplayed()
            row("template:catalog-0|MORNING").assertDoesNotExist()
            compose.runOnUiThread { host.closeTransientState() }
            compose.waitForIdle()
            bind(host, TodayUiModel.empty(), placeholder, all = true, priorityOrder = false, todayLoading = true, catalogLoading = true)
            bind(host, model, placeholder, all = true, priorityOrder = false, catalogLoading = true)
            bind(host, model, catalog, all = true, priorityOrder = false)
            row(focusKey).assertIsDisplayed()
            row("template:catalog-0|MORNING").assertDoesNotExist()
            compose.runOnIdle { assertTrue(actions.isEmpty()) }
        }
    }

    // The expanded group renders Android vector drawables through Compose's VectorPainter.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun hiddenGroupRestoresByIdentityWithoutFallingBackOrOfferingRewardActions() {
        val focus = FocusTaskFixtures.task("task", "Verborgene Routine").occurrence("hidden-run")
            .steps(listOf(FocusTaskFixtures.simpleStep("step", "Verborgener Schritt", false))).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val execution = TodayUiModel.OpenTask(timeline, focus)
        val hidden = TodayUiModel(XpProgress(0), null, emptyList(), emptyList(), emptyList(),
            emptyList(), listOf(timeline), listOf(execution))
        val restored = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(execution), emptyList())
        val hiddenKey = "hidden:OCCURRENCE:hidden-run"
        val executionKey = "OCCURRENCE:hidden-run"
        withHost { host ->
            assertTrue(TodayComposeHostView.supports(
                TodayScreenStateFixtures.today(hidden, FocusStepLimit.AUTO, TimerManager.Snapshot.empty()), false))
            bind(host, hidden, TaskListCatalog.empty(), all = false)
            compose.onNodeWithTag("today:hidden").assertIsDisplayed()
            row(hiddenKey).assertDoesNotExist()
            compose.onNodeWithTag("today:hidden").performClick()
            row(hiddenKey).assertIsDisplayed()
            compose.onNodeWithTag("prototype:vessel").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task-header").assertDoesNotExist()

            bind(host, hidden, TaskListCatalog.empty(), all = true)
            compose.onNodeWithTag("today:hidden").assertDoesNotExist()
            row(executionKey).assertIsDisplayed()
            bind(host, hidden, TaskListCatalog.empty(), all = false)
            row(hiddenKey).assertIsDisplayed()

            compose.onNodeWithContentDescription(host.context.getString(R.string.today_restore_task, timeline.title))
                .performClick()
            compose.runOnIdle {
                assertEquals(1, actions.size)
                assertEquals(TodayAction.Kind.RESTORE_TASK, actions.single().kind)
                assertEquals(executionKey, actions.single().target.item.key())
            }
            // No local write: it remains hidden until the authoritative model changes.
            row(hiddenKey).assertIsDisplayed()
            bind(host, restored, TaskListCatalog.empty(), all = false)
            compose.onNodeWithTag("today:hidden").assertDoesNotExist()
            row(hiddenKey).assertDoesNotExist()
            row(executionKey).assertIsDisplayed()
        }
    }

    @Test fun activeRestBlocksExpandedAndCompactActionsEvenWhenAnotherTimerIsDisplayed() {
        val progress = RepetitionProgressUiModel.sets(3, 12, listOf(12))
        val focus = FocusTaskFixtures.task("task", "Training").occurrence("execution")
            .steps(listOf(
                FocusTaskFixtures.step("expanded", "Rudern").amount("3 × 12").repetition(progress).build(),
                FocusTaskFixtures.step("compact", "Kniebeugen").amount("3 × 12").repetition(progress).build(),
            )).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
            .select("OCCURRENCE:execution")
        fun timer(id: String, step: String, kind: TimerSession.Kind, state: TimerSession.State, notification: Int) =
            TimerSession(id, step, "Training", kind, state, 30,
                if (state == TimerSession.State.FINISHED) 0L else 30_000L,
                if (state == TimerSession.State.RUNNING) 31_000L else 0L,
                if (state == TimerSession.State.RUNNING) 61_000L else 0L,
                notification, true, 7)
        val duration = timer("duration", "expanded", TimerSession.Kind.DURATION, TimerSession.State.RUNNING, 1)
        val finished = timer("finished", "compact", TimerSession.Kind.DURATION, TimerSession.State.FINISHED, 2)
        val running = timer("running", "expanded", TimerSession.Kind.REST, TimerSession.State.RUNNING, 3)
        val paused = timer("paused", "compact", TimerSession.Kind.REST, TimerSession.State.PAUSED, 4)
        val finishedRest = running.finished().observed()
        val otherRest = timer("other", "other-step", TimerSession.Kind.REST, TimerSession.State.RUNNING, 5)
        fun snapshot(vararg timers: TimerSession) = TimerManager.Snapshot.of(timers.toList(), 1_000L, true, true)
        fun reward(id: String) = compose.onNodeWithTag("prototype:step:$id:reward", useUnmergedTree = true)
        fun hasRecordAction(id: String, label: String) =
            compose.onNodeWithTag("prototype:step:$id", useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsActions.CustomActions].any { it.label == label }

        withHost { host ->
            val recordLabel = host.context.getString(R.string.swipe_record_set)
            bind(host, model, TaskListCatalog.empty(), all = false, timers = snapshot(finishedRest, otherRest))
            for (id in listOf("expanded", "compact")) {
                reward(id).assertIsEnabled()
                assertTrue(hasRecordAction(id, recordLabel))
            }
            compose.onNodeWithTag("prototype:step:expanded:plus", useUnmergedTree = true).assertExists()

            // forStep returns a duration, but the same step also has an active REST.
            bind(host, model, TaskListCatalog.empty(), all = false,
                timers = snapshot(duration, finished, running, paused))
            for (id in listOf("expanded", "compact")) {
                reward(id).assertIsNotEnabled()
                assertFalse(hasRecordAction(id, recordLabel))
            }
            compose.onNodeWithTag("prototype:step:expanded:plus", useUnmergedTree = true).assertDoesNotExist()

            bind(host, model, TaskListCatalog.empty(), all = false, timers = snapshot(finishedRest, otherRest))
            for (id in listOf("expanded", "compact")) {
                reward(id).assertIsEnabled()
                assertTrue(hasRecordAction(id, recordLabel))
            }
            compose.onNodeWithTag("prototype:step:expanded:plus", useUnmergedTree = true).assertExists()
        }
    }

    @Test fun missingBootIdentityKeepsRestPendingInInlineAndStandaloneFocus() {
        val progress = RepetitionProgressUiModel.sets(3, 12, listOf(12))
        val focus = FocusTaskFixtures.task("task", "Training").occurrence("execution")
            .steps(listOf(FocusTaskFixtures.step("sets", "Rudern").amount("3 × 12")
                .repetition(progress).build())).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val inline = TodayUiModel(XpProgress(0), focus, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        val standalone = TodayUiModel(XpProgress(0), focus, emptyList(), emptyList())
        val duration = TimerSession("duration:sets", "sets", "Training", TimerSession.Kind.DURATION,
            TimerSession.State.RUNNING, 30, 30_000L, 31_000L, 61_000L, 1, false, 7)
        val rest = TimerSession("rest:sets", "sets", "Training", TimerSession.Kind.REST,
            TimerSession.State.RUNNING, 30, 30_000L, 31_000L, 61_000L, 2, false, 7)
        val persisted = linkedMapOf(duration.id to duration, rest.id to rest)
        val writes = mutableListOf<String>()
        val store = object : TimerSessionStore {
            override fun <T : Any?> inTransaction(action: java.util.function.Supplier<T>): T = action.get()
            override fun canStartForStep(stepId: String) = stepId == "sets"
            override fun forStep(stepId: String) = all().filter { it.stepId == stepId }
            override fun all() = persisted.values.toList()
            override fun find(id: String): TimerSession? = persisted[id]
            override fun put(session: TimerSession) { writes.add(session.id); persisted[session.id] = session }
            override fun delete(id: String) { writes.add(id); persisted.remove(id) }
        }
        var boot: Int? = null
        val clock = object : TimerClock {
            override fun bootCount(): Int? = boot
            override fun elapsedRealtime() = 1_000L
            override fun epochMillis() = 31_000L
        }
        val scheduled = mutableListOf<String>()
        val scheduler = object : TimerScheduler {
            override fun schedule(session: TimerSession): Boolean { scheduled.add(session.id); return true }
            override fun cancel(session: TimerSession) {}
            override fun exactAlarmsAvailable() = true
        }
        withHost { host ->
            val owner = TimerManager(store, scheduler, TimerNotificationPublisher(host.context),
                clock, java.util.concurrent.Executor { it.run() }, AndroidAppLogger())
            val recordLabel = host.context.getString(R.string.swipe_record_set)
            val timer = compose.onNodeWithTag("prototype:step:sets:timer", useUnmergedTree = true)
            val toggle = compose.onNodeWithTag("prototype:step:sets:timer-toggle")
            val reset = compose.onNodeWithTag("prototype:step:sets:timer-reset")
            val reward = compose.onNodeWithTag("prototype:step:sets:reward", useUnmergedTree = true)
            fun assertBlocked() {
                reward.assertIsNotEnabled()
                val config = compose.onNodeWithTag("prototype:step:sets", useUnmergedTree = true)
                    .fetchSemanticsNode().config
                assertFalse(config[SemanticsActions.CustomActions].any { it.label == recordLabel })
                compose.onNodeWithTag("prototype:step:sets:plus", useUnmergedTree = true).assertDoesNotExist()
            }
            try {
                compose.runOnUiThread { owner.reconcile() }
                val pending = owner.snapshot()
                assertTrue(pending.recoveryPending(duration))
                assertTrue(pending.recoveryPending(rest))
                assertEquals(rest.id, pending.forStep("sets").id)
                assertTrue(scheduled.isEmpty())
                for (model in listOf(inline, standalone)) {
                    bind(host, model, TaskListCatalog.empty(), all = false, timers = pending)
                    timer.assertTextEquals(host.context.getString(R.string.timer_recovery_pending)).assertIsDisplayed()
                    toggle.assertDoesNotExist()
                    reset.assertTextEquals(host.context.getString(R.string.timer_skip_rest)).assertIsDisplayed()
                    assertBlocked()
                }
                compose.runOnIdle {
                    assertTrue(actions.isEmpty())
                    assertTrue(writes.isEmpty())
                }
                // The pending REST, not the earlier DURATION, receives the explicit Skip.
                reset.performClick()
                compose.runOnIdle {
                    assertEquals(TodayAction.Kind.RESET_TIMER, actions.single().kind)
                    assertEquals(rest.id, actions.single().id)
                    assertTrue(writes.isEmpty()) // The host only emits the action.
                }
                // Return of the boot identity retries through the real foreground contract.
                compose.runOnUiThread { boot = 7; owner.refreshCapabilities() }
                val recovered = owner.snapshot()
                assertFalse(recovered.recoveryPending(duration))
                assertFalse(recovered.recoveryPending(rest))
                assertEquals(setOf(duration.id, rest.id), scheduled.toSet())
                assertEquals(duration.id, recovered.forStep("sets").id)
                for (model in listOf(inline, standalone)) {
                    bind(host, model, TaskListCatalog.empty(), all = false, timers = recovered)
                    timer.assertIsDisplayed()
                    toggle.assertTextEquals(host.context.getString(R.string.timer_pause)).assertIsDisplayed()
                    assertBlocked() // The restored active REST still blocks another set.
                }
                compose.runOnIdle {
                    assertEquals(1, actions.size)
                    assertEquals(listOf(duration, rest), persisted.values.toList())
                    assertTrue(writes.isEmpty())
                }
                // Dispatch the captured explicit Skip, then publish the authoritative snapshot.
                compose.runOnUiThread { owner.reset(actions.single().id) }
                bind(host, standalone, TaskListCatalog.empty(), all = false, timers = owner.snapshot())
                reward.assertIsEnabled()
                assertEquals(listOf(rest.id), writes)
                assertEquals(listOf(duration), persisted.values.toList())
            } finally {
                compose.runOnUiThread { owner.reset(rest.id); owner.reset(duration.id) }
            }
        }
    }

    // Real title gestures and real host rejection, without a second order owner or a
    // database write. The two action sinks are deliberately left unacknowledged.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun rejectedTaskDropsRestoreBothAuthoritativeOrdersWithoutWaitingForAnotherRead() {
        val a = FocusTaskFixtures.task("task-a", "Aufgabe A").occurrence("run-a").build()
        val b = FocusTaskFixtures.task("task-b", "Aufgabe B").occurrence("run-b").build()
        val first = FocusTaskFixtures.timeline(a, "", 1L)
        val second = FocusTaskFixtures.timeline(b, "", 2L)
        val model = TodayUiModel(XpProgress(0), null,
            listOf(TimelineItemUiModel.task(first), TimelineItemUiModel.task(second)),
            emptyList(), emptyList(),
            listOf(TodayUiModel.OpenTask(first, a), TodayUiModel.OpenTask(second, b)), emptyList())
        val definition = TaskDefinition.basic("Vorlage", TaskSlot.MORNING, Recurrence.DAILY,
            1, 0, emptyList())
        val due = LocalDate.of(2026, 12, 17)
        val catalog = TaskListCatalog(TaskCatalog(listOf(
            catalogItem(Task.create(TaskId.of("template-a"), definition, due, 1L), TaskSlot.MORNING),
            catalogItem(Task.create(TaskId.of("template-b"), definition, due, 2L), TaskSlot.MORNING),
        )), TaskListFilter.defaults())
        fun assertOrder(source: String, anchor: String, after: Boolean) {
            row(source).assertIsDisplayed()
            row(anchor).assertIsDisplayed()
            val sourceY = row(source).fetchSemanticsNode().boundsInRoot.center.y
            val anchorY = row(anchor).fetchSemanticsNode().boundsInRoot.center.y
            assertTrue("Unexpected visible order: $source / $anchor", if (after) sourceY > anchorY else sourceY < anchorY)
        }
        withHost { host ->
            for (all in listOf(false, true)) {
                val source = if (all) "template:template-a|MORNING" else "OCCURRENCE:run-a"
                val anchor = if (all) "template:template-b|MORNING" else "OCCURRENCE:run-b"
                bind(host, if (all) TodayUiModel.empty() else model,
                    if (all) catalog else TaskListCatalog.empty(), all)
                assertOrder(source, anchor, after = false)
                dragTaskBetween(source, anchor, all, abort = true)
                assertOrder(source, anchor, after = false)
                compose.runOnIdle {
                    assertTrue(actions.isEmpty())
                    assertTrue(catalogActions.isEmpty())
                }
                if (all) {
                    val inserted = Task.create(TaskId.of("template-before"), definition, due, 0L)
                    val changed = TaskListCatalog(TaskCatalog(listOf(catalogItem(inserted, TaskSlot.MORNING)) + catalog.source.items), TaskListFilter.defaults())
                    dragTaskBetween(source, anchor, all, abort = false) {
                        bind(host, TodayUiModel.empty(), changed, all = true)
                    }
                    assertOrder(source, anchor, after = false)
                    compose.runOnIdle {
                        assertTrue(actions.isEmpty())
                        assertTrue(catalogActions.isEmpty())
                    }
                    bind(host, TodayUiModel.empty(), catalog, all = true)
                }
                dragTaskBetween(source, anchor, all, abort = false)
                assertOrder(source, anchor, after = true)
                compose.runOnIdle {
                    if (all) {
                        assertTrue(actions.isEmpty())
                        val action = catalogActions.single() as TaskManagementAction.ReorderPriority
                        assertEquals(TaskId.of("template-a"), action.source)
                        assertEquals(TaskId.of("template-b"), action.target)
                        assertTrue(action.after)
                    } else {
                        assertTrue(catalogActions.isEmpty())
                        val action = actions.single()
                        assertEquals(TodayAction.Kind.REORDER_TASK, action.kind)
                        assertEquals(source, action.id)
                        assertEquals(anchor, action.relatedId)
                        assertEquals(1, action.value)
                    }
                }
                // No bind or database read here: the existing failure callback must
                // immediately discard the optimistic order on its own.
                compose.runOnUiThread { host.rejectPendingDrop() }
                compose.waitForIdle()
                assertOrder(source, anchor, after = false)
                compose.runOnIdle {
                    assertEquals(if (all) 0 else 1, actions.size)
                    assertEquals(if (all) 1 else 0, catalogActions.size)
                    actions.clear()
                    catalogActions.clear()
                }
            }
        }
    }

    @Test fun priorityDragMovesBothPlacementsOfEachDefinitionAsOneGroup() {
        val definition = TaskDefinition.basic("Vorlage", TaskSlot.MORNING, Recurrence.DAILY,
            1, 0, emptyList())
        val due = LocalDate.of(2026, 12, 17)
        val a = Task.create(TaskId.of("group-a"), definition, due, 1L)
        val b = Task.create(TaskId.of("group-b"), definition, due, 2L)
        val catalog = TaskListCatalog(TaskCatalog(listOf(
            catalogItem(a, TaskSlot.MORNING, TaskSlot.EVENING),
            catalogItem(b, TaskSlot.MORNING, TaskSlot.EVENING),
        )), TaskListFilter.defaults())
        val aFirst = "template:group-a|MORNING"
        val aLast = "template:group-a|EVENING"
        val bFirst = "template:group-b|MORNING"
        val bLast = "template:group-b|EVENING"
        val original = listOf(aFirst, aLast, bFirst, bLast)
        val moved = listOf(bFirst, bLast, aFirst, aLast)
        fun assertOrder(expected: List<String>) {
            val positions = expected.map { key ->
                row(key).assertIsDisplayed()
                row(key).fetchSemanticsNode().boundsInRoot.center.y
            }
            assertTrue("All placements must retain their relative order: $expected / $positions",
                positions.zipWithNext().all { (first, second) -> first < second })
        }
        fun assertOnlyPriorityAction(source: TaskId, target: TaskId, after: Boolean) {
            compose.runOnIdle {
                assertTrue(actions.isEmpty())
                val action = catalogActions.single() as TaskManagementAction.ReorderPriority
                assertEquals(source, action.source)
                assertEquals(target, action.target)
                assertEquals(after, action.after)
                catalogActions.clear()
            }
        }
        withHost { host ->
            bind(host, TodayUiModel.empty(), catalog, all = true)
            assertOrder(original)
            // Dropping one placement over another of the same definition is not a write.
            dragTaskBetween(aFirst, aLast, template = true, abort = false)
            assertOrder(original)
            compose.runOnIdle {
                assertTrue(actions.isEmpty())
                assertTrue(catalogActions.isEmpty())
            }
            // Lift the second placement, but move the entire group after the target group.
            dragTaskBetween(aLast, bLast, template = true, abort = false)
            assertOrder(moved)
            assertOnlyPriorityAction(a.id, b.id, after = true)
            compose.runOnUiThread { host.rejectPendingDrop() }
            compose.waitForIdle()
            assertOrder(original)
            // The opposite direction must use the first target boundary, not split the group.
            dragTaskBetween(bLast, aFirst, template = true, abort = false, after = false)
            assertOrder(moved)
            assertOnlyPriorityAction(b.id, a.id, after = false)
            compose.runOnUiThread { host.rejectPendingDrop() }
            compose.waitForIdle()
            assertOrder(original)
        }
    }

    private fun dragTaskBetween(source: String, anchor: String, template: Boolean, abort: Boolean,
                after: Boolean = true, duringHold: (() -> Unit)? = null) {
        val list = compose.onNodeWithTag("today:list", useUnmergedTree = true)
        val origin = list.fetchSemanticsNode().boundsInRoot.topLeft
        val header = if (template) row(source) else compose.onNode(
            hasTestTag("prototype:task-header") and hasAnyAncestor(hasTestTag("today:row:$source")),
            useUnmergedTree = true)
        val start = header.fetchSemanticsNode().boundsInRoot.center - origin
        val destination = row(anchor).fetchSemanticsNode().boundsInRoot
        val end = Offset(destination.center.x,
            if (after) destination.bottom - 3f else destination.top + 3f) - origin
        list.performTouchInput {
            down(start)
            advanceEventTime(700)
            moveTo(start)
            for (i in 1..12) moveTo(start + (end - start) * (i / 12f))
        }
        if (duringHold != null) {
            compose.waitForIdle()
            duringHold()
        }
        list.performTouchInput { if (abort) cancel() else up() }
        compose.waitForIdle()
    }

    private fun row(key: String) = compose.onNodeWithTag("today:row:$key", useUnmergedTree = true)

    private fun bind(host: TodayComposeHostView, model: TodayUiModel, catalog: TaskListCatalog, all: Boolean,
                     timers: TimerManager.Snapshot = TimerManager.Snapshot.empty(),
                     todayLoading: Boolean = false, catalogLoading: Boolean = false,
                     listActions: BiConsumer<TaskListFilter, Boolean?> = BiConsumer { _, _ -> },
                     navigate: Consumer<NavigationDestination> = Consumer { }, priorityOrder: Boolean? = null) {
        compose.runOnUiThread {
            host.bind(TodayScreenStateFixtures.today(model, FocusStepLimit.AUTO, timers).withLoading(todayLoading), palette, catalog, priorityOrder, all,
                TodayActionSink { actions.add(it) }, TaskManagementActionSink { catalogActions.add(it) },
                listActions, navigate, anchors, catalogLoading)
        }
        compose.waitForIdle()
    }

    private fun withHost(block: (TodayComposeHostView) -> Unit) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            lateinit var host: TodayComposeHostView
            compose.runOnUiThread {
                val activity = controller.setup().get()
                host = TodayComposeHostView(activity).also { it.id = R.id.today_compose_host }
                activity.setContentView(host)
            }
            try { block(host) }
            finally { compose.runOnUiThread { host.dispose() } }
        }
    }
}
