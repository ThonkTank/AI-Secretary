package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.presentation.tasklist.*
import de.thonktank.autosecretary.presentation.today.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

internal fun catalogItem(task: Task, vararg slots: TaskSlot): TaskCatalog.Item =
    TaskCatalog.Item(task, emptyList(), slots.map {
        TaskScheduleEntry("${task.id.value}|${it.name}", task.id, it, task.catalogOrder)
    })

class TodayListRowsTest {
    private val date = LocalDate.of(2026, 12, 8)
    private fun task(id: String, execution: String, order: Long): TodayUiModel.OpenTask {
        val detail = FocusTaskFixtures.task(id, "Gleicher Titel").occurrence(execution)
            .steps(listOf(FocusTaskFixtures.simpleStep("$execution-step", "Schritt", false))).build()
        return TodayUiModel.OpenTask(FocusTaskFixtures.timeline(detail, "", order), detail)
    }

    @Test fun projectedRowsKeepDistinctExecutionAndPlacementKeysAcrossScopes() {
        val first = task("same", "run-1", 1)
        val second = task("same", "run-2", 2)
        val model = TodayUiModel(XpProgress(0), first.detail,
            listOf(TimelineItemUiModel.task(first.row)), emptyList(), emptyList(),
            listOf(first), emptyList(), listOf(second))
        val definition = TaskDefinition.basic("Später", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, emptyList())
        val future = Task.create(TaskId.of("future"), definition, date.plusDays(2), 3L)
        val catalog = TaskListCatalog(TaskCatalog(listOf(catalogItem(future, TaskSlot.MORNING, TaskSlot.EVENING))), TaskListFilter.defaults())
        val today = TodayListRows.project(model, catalog, false, false)
        val all = TodayListRows.project(model, catalog, true, false)
        assertEquals(listOf("OCCURRENCE:run-1"), today.map { it.key })
        assertEquals(listOf("OCCURRENCE:run-1", "OCCURRENCE:run-2",
            "template:future|MORNING", "template:future|EVENING"), all.map { it.key })
        val runs = all.filterIsInstance<TodayListRow.Execution>()
        assertSame(first, runs[0].execution)
        assertSame(second, runs[1].execution)
        assertEquals(2, runs.size)
        assertTrue(runs.all { it.multiple })
        assertTrue(TodayListRows.supports(model, true))
    }

    @Test fun sameCatalogSupportsBothSortOrdersWithoutRebuildingTheCatalog() {
        val definition = TaskDefinition.basic("Aufgabe", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, emptyList())
        val normal = Task.create(TaskId.of("normal"), definition, date, 1L)
        val high = Task.create(TaskId.of("high"), definition, date, 2L).withPriority(TaskPriority.HIGH)
        val catalog = TaskListCatalog(TaskCatalog(listOf(
            catalogItem(normal, TaskSlot.MORNING, TaskSlot.EVENING),
            catalogItem(high, TaskSlot.EVENING),
        )), TaskListFilter.defaults())
        val model = TodayUiModel.empty()
        assertEquals(listOf("template:normal|MORNING", "template:normal|EVENING", "template:high|EVENING"),
            TodayListRows.project(model, catalog, true, false).map { it.key })
        assertEquals(listOf("template:high|EVENING", "template:normal|MORNING", "template:normal|EVENING"),
            TodayListRows.project(model, catalog, true, true).map { it.key })
    }

    @Test fun normalMenuUsesCurrentScopeRowAndExactExecutionIdentity() {
        val first = task("same", "run-1", 1)
        val second = task("same", "run-2", 2)
        val row = first.row
        // The shared projection replaces a partial Today row with its full All row.
        val todayRow = TimelineTaskUiModel.of(row.actionTarget, row.taskId, row.title, row.slot,
            row.softTime, listOf(TimelineStepUiModel.completion(false)), false, false, 1L, row.reward)
        val fullRow = TimelineTaskUiModel.of(row.actionTarget, row.taskId, row.title, row.slot,
            row.softTime, listOf(TimelineStepUiModel.completion(false), TimelineStepUiModel.completion(false)),
            false, false, 1L, row.reward)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(todayRow)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(todayRow, first.detail)),
            emptyList(), listOf(TodayUiModel.OpenTask(fullRow, first.detail), second))
        val catalog = TaskListCatalog.empty()
        val key = row.actionTarget.item.key()
        assertSame(todayRow, NormalTaskActions.menuRow(model, catalog, false, key))
        assertSame(fullRow, NormalTaskActions.menuRow(model, catalog, true, key))
        assertNull(NormalTaskActions.menuRow(model, catalog, false, second.row.actionTarget.item.key()))
        assertSame(second.row, NormalTaskActions.menuRow(model, catalog, true, second.row.actionTarget.item.key()))
        assertNull(NormalTaskActions.menuRow(model, catalog, true, "OCCURRENCE:missing"))
        assertNull(NormalTaskActions.menuRow(model,
            TaskListCatalog(TaskCatalog(emptyList()), TaskListFilter.defaults().withQuery("excluded")), true, key))
        assertEquals(TodayAction.Kind.REQUEST_END_DAY, NormalTaskActions.right(todayRow).action().kind)
        val completed = TimelineTaskUiModel.of(row.actionTarget, row.taskId, row.title, row.slot,
            row.softTime, listOf(TimelineStepUiModel.completion(true)), false, false, 1L, row.reward)
        assertEquals(R.string.action_complete, NormalTaskActions.right(completed).label())
        assertEquals(TodayAction.Kind.COLLECT_READY, NormalTaskActions.right(completed).action().kind)
        assertEquals("run-1", NormalTaskActions.right(completed).action().id)
        assertEquals(R.string.today_end_day, NormalTaskActions.right(fullRow).label())
        assertEquals(TodayAction.Kind.REQUEST_END_DAY, NormalTaskActions.right(fullRow).action().kind)
        assertSame(row.actionTarget, NormalTaskActions.right(fullRow).action().target)
        assertEquals(R.string.swipe_tomorrow, NormalTaskActions.left(second.row).label())
        assertEquals("run-2", NormalTaskActions.left(second.row).action().id)
    }

    @Test fun calendarKeysSurviveUnrelatedInsertionsAndDistinguishDuplicates() {
        val event = CalendarEventSnapshot("09:00", "Termin", date.atTime(9, 0).atZone(ZoneOffset.UTC))
        val before = TodayUiModel.empty().withCalendar(listOf(event, event))
        val after = TodayUiModel.empty().withCalendar(listOf(CalendarEventSnapshot("08:00", "Früher", date.atTime(8, 0).atZone(ZoneOffset.UTC)), event, event))
        val first = TodayListRows.project(before, TaskListCatalog.empty(), false).map { it.key }
        val second = TodayListRows.project(after, TaskListCatalog.empty(), false).map { it.key }
        assertEquals(2, first.toSet().size)
        assertEquals(first, second.drop(1))
    }

    @Test fun hiddenRowsNoLongerForceAFallbackAndRemainOutsideTheNormalTodayProjection() {
        val hidden = task("hidden", "hidden-1", 1)
        val model = TodayUiModel(XpProgress(0), null, emptyList(), emptyList(), emptyList(),
            emptyList(), listOf(hidden.row), listOf(hidden))
        assertTrue(TodayListRows.supports(model, false))
        assertTrue(TodayListRows.supports(model, true))
        assertTrue(TodayListRows.project(model, TaskListCatalog.empty(), false).isEmpty())
        assertEquals(listOf("OCCURRENCE:hidden-1"), TodayListRows.project(model, TaskListCatalog.empty(), true).map { it.key })
    }

    @Test fun flowSheetIsNotAccidentallyTreatedAsANormalExecution() {
        val focus = task("flow", "flow-run", 1)
        val target = TaskActionTarget.of("flow", TodayItemTarget.flowTaskSheet("flow-run"),
            "Ablauf", TaskSlot.MORNING, true, false)
        val row = TimelineTaskUiModel.of(target, "flow", "Ablauf", TaskSlot.MORNING, "",
            emptyList(), false, false, 1L, focus.row.reward)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(row)), emptyList())
        assertTrue(TodayListRows.supports(model, false))
        assertTrue(TodayListRows.supports(model, true))
        assertNull(NormalTaskActions.right(row, null, false))
        assertEquals(TodayAction.Kind.TOMORROW, NormalTaskActions.left(row).action().kind)
        assertEquals("FLOW_TASK_SHEET:flow-run",
            TodayListRows.project(model, TaskListCatalog.empty(), false).single().key)
    }

    @Test fun flowMenuResolvesScopeAndRunIdentityWithoutHeaderView() {
        val target = TaskActionTarget.of("flow", TodayItemTarget.flowTaskSheet("flow-run"),
            "Ablauf", TaskSlot.MORNING, true, false)
        val reward = RewardBreakdown.fromStage(10, 0)
        val vessel = XpVesselUiModel.of(reward, 0, 1, false,
            RewardTextFormatter(java.util.Locale.GERMANY))
        val candidate = FocusStepUiModel.executable("candidate-1", "Start", "", "", false,
            StepExecutionUiAction.startFlowCandidate("candidate-1"), null, reward, 0)
        val focus = FocusTaskUiModel.builder(target).steps(listOf(candidate), 1)
            .allowBulkComplete(false).reward(reward, vessel).build()
        val row = FocusTaskFixtures.timeline(focus, "", 1L)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(row)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(row, focus)), emptyList())
        val key = row.actionTarget.item.key()
        assertSame(row, NormalTaskActions.menuRow(model, TaskListCatalog.empty(), false, key))
        assertSame(focus, NormalTaskActions.menuDetail(model, false, key))
        assertNull(NormalTaskActions.menuRow(model, TaskListCatalog.empty(), false, "FLOW_TASK_SHEET:other"))
        assertNull(NormalTaskActions.menuRow(model,
            TaskListCatalog(TaskCatalog(emptyList()), TaskListFilter.defaults().withQuery("excluded")), false, key))
        val choice = NormalTaskActions.right(row, NormalTaskActions.menuDetail(model, false, key), false)
        assertEquals(R.string.swipe_start_flow, choice.label())
        assertEquals("candidate-1", choice.stepAction().stepId)
        assertNull(choice.action())
    }

    @Test fun largeCatalogKeepsEveryPlacementWithoutCreatingViewState() {
        val definition = TaskDefinition.basic("Aufgabe", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, emptyList())
        val placements = (0 until 1200).map { index ->
            val item = Task.create(TaskId.of("task-$index"), definition, date.plusDays(1), index.toLong())
            catalogItem(item, TaskSlot.MORNING)
        }
        val rows = TodayListRows.project(TodayUiModel.empty(), TaskListCatalog(TaskCatalog(placements), TaskListFilter.defaults()), true, false)
        assertEquals(1200, rows.size)
        assertEquals(1200, rows.map { it.key }.toSet().size)
        assertEquals("template:task-1199|MORNING", rows.last().key)
    }
}
