package de.thonktank.autosecretary.presentation.flowruns

/** Stable Compose semantics for accessibility and instrumentation. */
object FlowRunsSemantics {
    const val SCREEN = "flow_runs_screen"
    const val BACK = "flow_runs_back"
    const val LOADING = "flow_runs_loading"
    const val CHANGING = "flow_runs_changing"
    const val ERROR = "flow_runs_error"
    const val ERROR_DISMISS = "flow_runs_error_dismiss"
    const val EMPTY = "flow_runs_empty"

    fun card(runId: String): String = "flow_runs_card__$runId"
    fun adjustWait(waitId: String): String = "flow-run:wait:$waitId"
}
