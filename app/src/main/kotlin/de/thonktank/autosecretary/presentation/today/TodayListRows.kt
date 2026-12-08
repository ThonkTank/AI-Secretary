package de.thonktank.autosecretary.presentation.today

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner

/** UI-only join. Filter, scope and order are still owned by TaskListProjection/StateOwner. */
internal sealed interface TodayListRow {
    val key: String
    val contentType: String

    data class Execution(
        val task: TimelineTaskUiModel,
        val execution: TodayUiModel.OpenTask?,
        val occurrences: Int,
    ) : TodayListRow {
        override val key = task.actionTarget.item.key()
        override val contentType = "execution"
    }

    data class Template(val placement: TaskListCatalog.Placement) : TodayListRow {
        override val key = "template:" + placement.cardKey
        override val contentType = "template"
    }

    data class Calendar(val event: CalendarEventSnapshot, override val key: String) : TodayListRow {
        override val contentType = "calendar"
    }
}

internal object TodayListRows {
    fun project(dashboard: TodayUiModel, catalog: TaskListCatalog, all: Boolean): List<TodayListRow> {
        val executions = LinkedHashMap<String, TodayUiModel.OpenTask>()
        for (item in dashboard.openTasks) executions[item.row.actionTarget.item.key()] = item
        if (all) for (item in dashboard.otherTasks) executions[item.row.actionTarget.item.key()] = item
        val occurrences = executions.values.groupingBy { it.row.taskId }.eachCount()
        val calendarDuplicates = mutableMapOf<String, Int>()
        val priority = TaskListStateOwner.priorityFor(all, catalog.priorityOrder)
        return TaskListProjection.rows(dashboard, catalog, all, priority).map { row ->
            val entry = row.entry()
            when {
                entry == null -> TodayListRow.Template(requireNotNull(row.definition()))
                entry.task != null -> {
                    val task = entry.task
                    TodayListRow.Execution(task, executions[TaskListDrop.rowKey(row)], occurrences[task.taskId] ?: 0)
                }
                else -> {
                    val event = requireNotNull(entry.event)
                    // The current calendar snapshot has no provider event ID. Use
                    // length-delimited content + duplicate ordinal, not list index.
                    val identity = "calendar:${event.minuteOfDay}:${event.time.length}:${event.time}:${event.title}"
                    val ordinal = calendarDuplicates.getOrDefault(identity, 0)
                    calendarDuplicates[identity] = ordinal + 1
                    TodayListRow.Calendar(event, "$identity:$ordinal")
                }
            }
        }
    }

    /** Stage 2A is intentionally opt-in and must never drop an unsupported card. */
    fun supports(dashboard: TodayUiModel, all: Boolean): Boolean {
        if (!all && dashboard.hiddenTasks.isNotEmpty()) return false
        if (dashboard.timeline.any { it.task?.actionTarget?.item?.kind?.let { kind ->
                kind != TodayItemTarget.Kind.OCCURRENCE
            } == true }) return false
        val candidates = if (all) dashboard.openTasks + dashboard.otherTasks else dashboard.openTasks
        if (candidates.any {
                it.row.actionTarget.item.kind != TodayItemTarget.Kind.OCCURRENCE ||
                    it.detail.chains.isNotEmpty()
            }) return false
        return dashboard.focus?.let {
            it.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE && it.chains.isEmpty() &&
                candidates.any { candidate -> candidate.row.actionTarget.item.key() == it.actionTarget.item.key() }
        } ?: true
    }
}
