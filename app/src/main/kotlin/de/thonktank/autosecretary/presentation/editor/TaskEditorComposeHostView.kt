package de.thonktank.autosecretary.presentation.editor

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.LocalDensity
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.TaskEditorScreenState
import java.time.LocalDate
import java.time.LocalTime

/**
 * Java-friendly mount boundary for the stateless Compose editor.
 *
 * The latest values are render inputs only. Every mutation is sent to [Listener] and must return
 * through the authoritative TaskEditorViewModel before it becomes visible.
 */
class TaskEditorComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    fun interface Listener {
        fun onAction(action: TaskEditorAction)
    }

    private var screen by mutableStateOf(TaskEditorScreenState(EditorUiState.closed(), emptyList()))
    private var palette by mutableStateOf(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO))
    private var today by mutableStateOf(LocalDate.now())
    private var listener: Listener? = null
    private var topInsetPx by mutableStateOf(0)
    private var bottomInsetPx by mutableStateOf(0)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    fun bind(
        state: TaskEditorScreenState,
        palette: DayPalette,
        today: LocalDate,
        listener: Listener,
    ) {
        this.listener = listener
        this.screen = state
        this.palette = palette
        this.today = today
    }

    fun handleBack(): Boolean {
        if (!screen.content.open) return false
        actions(screen.inputGeneration)(TaskEditorAction.back())
        return true
    }

    fun setContentInsets(topPx: Int, bottomPx: Int) {
        topInsetPx = topPx.coerceAtLeast(0)
        bottomInsetPx = bottomPx.coerceAtLeast(0)
    }

    fun dispose() {
        listener = null
        disposeComposition()
    }

    @Composable
    override fun Content() {
        val density = LocalDensity.current
        val focusedInputTag = rememberSaveable { mutableStateOf<String?>(null) }
        val generation = screen.inputGeneration
        val onAction = remember(generation) { actions(generation) }
        CompositionLocalProvider(LocalEditorFocusedInputTag provides focusedInputTag) {
            TaskEditorComposeScreen(
                screen.content,
                palette,
                today,
                onAction,
                contentTopInset = with(density) { topInsetPx.toDp() },
                contentBottomInset = with(density) { bottomInsetPx.toDp() },
                sheet = screen,
            )
        }
    }

    /** A native picker retains this generation even after a later editor has been bound. */
    private fun actions(generation: Long): (TaskEditorAction) -> Unit = { action ->
        listener?.onAction(TaskEditorAction.input(generation, action))
    }
}
