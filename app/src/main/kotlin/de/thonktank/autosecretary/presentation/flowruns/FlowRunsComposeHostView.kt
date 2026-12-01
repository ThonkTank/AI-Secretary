package de.thonktank.autosecretary.presentation.flowruns

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.FlowRunsScreenState
import java.time.LocalTime

/** Java-friendly interaction boundary between the stateless screen and its Activity host. */
interface FlowRunsComposeCallbacks {
    fun onAdjustWait(runId: String, waitId: String, readyAtEpochMillis: Long)
    fun onBack()
    fun onDismissError(errorId: Long)
}

/** Compose host that mirrors only values published by the existing FlowRunsViewModel. */
class FlowRunsComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    private var state by mutableStateOf(FlowRunsScreenState.idle())
    private var palette by mutableStateOf(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO))
    private var callbacks: FlowRunsComposeCallbacks? = null

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
    }

    fun bind(
        state: FlowRunsScreenState,
        palette: DayPalette,
        callbacks: FlowRunsComposeCallbacks,
    ) {
        this.state = state
        this.palette = palette
        this.callbacks = callbacks
    }

    fun dispose() {
        callbacks = null
        disposeComposition()
    }

    @Composable
    override fun Content() {
        FlowRunsComposeScreen(
            state = state,
            palette = palette,
            callbacks = callbacks ?: NoopFlowRunsCallbacks,
        )
    }
}

private object NoopFlowRunsCallbacks : FlowRunsComposeCallbacks {
    override fun onBack() = Unit
    override fun onAdjustWait(runId: String, waitId: String, readyAtEpochMillis: Long) = Unit
    override fun onDismissError(errorId: Long) = Unit
}
