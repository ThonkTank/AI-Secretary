package de.thonktank.autosecretary.presentation.today

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import java.time.LocalDate
import java.util.function.BiConsumer
import java.util.function.Supplier

/** Stable connections to the existing screen owners. The list owns only its presentation. */
internal class ListActions(
    val today: TodayActionSink,
    val catalog: TaskManagementActionSink,
    val filter: BiConsumer<TaskListFilter, Boolean?>,
    val manage: Runnable,
    val add: Runnable,
    val rewards: RewardAnchorRegistry,
)

internal data class ListInput(
    val state: TodayScreenState,
    val palette: DayPalette,
    val date: LocalDate,
    val catalog: TaskListCatalog,
    val order: Boolean?,
    val catalogLoading: Boolean,
    val projection: TaskListProjection,
)

class TodayComposeHostView(
    context: Context,
    private val date: Supplier<LocalDate>,
    add: Runnable,
    today: TodayActionSink,
    catalogActions: TaskManagementActionSink,
    filter: BiConsumer<TaskListFilter, Boolean?>,
    manage: Runnable,
    rewards: RewardAnchorRegistry,
) : AbstractComposeView(context) {
    private var rejectionGeneration by mutableStateOf(0)
    fun rejectPendingDrop() { rejectionGeneration++ }

    private val actions = ListActions(today, catalogActions, filter, manage, add, rewards)
    private var input by mutableStateOf<ListInput?>(null)

    fun bind(state: TodayScreenState, palette: DayPalette, catalog: TaskListCatalog,
             order: Boolean?, catalogLoading: Boolean) {
        val day = state.today()
        val priority = day.scope.priorityFor(order)
        val rows = input?.projection?.takeIf { it.matches(day, catalog, priority) }
            ?: TaskListProjection(day, catalog, priority)
        input = ListInput(state, palette, date.get(), catalog, order, catalogLoading, rows)
    }

    fun closeTransientState() { input = null }

    @Composable
    override fun Content() {
        val positions = rememberSaveableStateHolder()
        val value = input ?: return
        positions.SaveableStateProvider(value.state.today().scope.name) {
            TodayComposeScreen(value, actions, rejectionGeneration)
        }
    }
}
