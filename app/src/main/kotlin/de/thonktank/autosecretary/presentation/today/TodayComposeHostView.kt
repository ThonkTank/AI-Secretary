package de.thonktank.autosecretary.presentation.today

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.NavigationDestination
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import java.util.function.BiConsumer
import java.util.function.Consumer

/** Real presentation boundary; never owns task, execution, filter, or persistence state. */
class TodayComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    private var input by mutableStateOf<Input?>(null)
    private var rejectionGeneration by mutableIntStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    fun bind(
        state: TodayScreenState,
        palette: DayPalette,
        catalog: TaskListCatalog,
        priorityOrder: Boolean?,
        all: Boolean,
        actions: TodayActionSink,
        catalogActions: TaskManagementActionSink,
        listActions: BiConsumer<TaskListFilter, Boolean?>,
        navigate: Consumer<NavigationDestination>,
        rewardAnchors: RewardAnchorRegistry,
        catalogLoading: Boolean,
    ) {
        require(supports(state, all)) { "Preview cannot silently omit unsupported Today rows" }
        input = Input(state, palette, catalog, priorityOrder, all, actions, catalogActions, listActions, navigate, rewardAnchors, catalogLoading)
    }

    fun rejectPendingDrop() { rejectionGeneration++ }

    fun closeTransientState() { input = null }

    fun dispose() {
        input = null
        disposeComposition()
    }

    @Composable
    override fun Content() {
        val scopes = rememberSaveableStateHolder()
        val value = input ?: return
        // Both tabs retain independent saved scroll anchors and transient display state.
        scopes.SaveableStateProvider(if (value.all) "all" else "today") {
            TodayComposeScreen(value.state, value.palette, value.catalog, value.priorityOrder, value.all,
                value.actions, value.catalogActions, value.listActions, value.navigate, value.rewardAnchors,
                value.catalogLoading, rejectionGeneration)
        }
    }

    private data class Input(
        val state: TodayScreenState,
        val palette: DayPalette,
        val catalog: TaskListCatalog,
        val priorityOrder: Boolean?,
        val all: Boolean,
        val actions: TodayActionSink,
        val catalogActions: TaskManagementActionSink,
        val listActions: BiConsumer<TaskListFilter, Boolean?>,
        val navigate: Consumer<NavigationDestination>,
        val rewardAnchors: RewardAnchorRegistry,
        val catalogLoading: Boolean,
    )

    companion object {
        @JvmStatic
        fun supports(state: TodayScreenState, all: Boolean): Boolean =
            TodayListRows.supports(state.today(), all)
    }
}
