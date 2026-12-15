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
    fun project(dashboard: TodayUiModel, catalog: TaskListCatalog, all: Boolean): List<TodayListRow> =
        project(dashboard, all, TaskListProjection.rows(dashboard, catalog, all,
            TaskListStateOwner.priorityFor(all, catalog.priorityOrder)))

    fun project(dashboard: TodayUiModel, all: Boolean, projected: List<TaskListProjection.Row>): List<TodayListRow> {
        val executions = LinkedHashMap<String, TodayUiModel.OpenTask>()
        for (item in dashboard.openTasks) executions[item.row.actionTarget.item.key()] = item
        if (all) for (item in dashboard.otherTasks) executions[item.row.actionTarget.item.key()] = item
        val occurrences = executions.values.groupingBy { it.row.taskId }.eachCount()
        val calendarDuplicates = mutableMapOf<String, Int>()
        return projected.map { row ->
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

    /** A missing visible execution is standalone only if neither execution list exists.
     * Filtered or other-scope executions must not turn into a standalone card. */
    fun standaloneFocusKey(dashboard: TodayUiModel, rows: List<TodayListRow>): String? {
        val key = dashboard.focus?.actionTarget?.item?.key() ?: return null
        if (rows.any { it is TodayListRow.Execution && it.key == key }) return null
        if (dashboard.openTasks.isNotEmpty() || dashboard.otherTasks.isNotEmpty()) return null
        return "focus:$key"
    }

    /** All known row/focus variants now use the same preview list; remove with the preview switch in 2C. */
    @Suppress("UNUSED_PARAMETER")
    fun supports(dashboard: TodayUiModel, all: Boolean): Boolean = true
}
