package de.thonktank.autosecretary.ui.today

import android.content.Context
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.presentation.today.TodayItemTarget
import de.thonktank.autosecretary.presentation.today.XpVesselUiModel
import java.util.WeakHashMap

/** Experimental access to existing package-owned graphics; it owns neither actions nor data. */
object PrototypeGraphicViews {
    private val dewBindings = WeakHashMap<DewDotView, DewBinding>()
    private val vesselBindings = WeakHashMap<XpVesselView, VesselBinding>()

    fun createDew(context: Context): DewDotView = DewDotView(context)

    /** The existing task dialog reads these actions; this header is never mounted or rendered. */
    fun menuHeader(context: Context, row: TimelineTaskUiModel, palette: DayPalette,
                   actions: TodayActionSink): SwipeHeader = SwipeHeader(context).apply {
        val right = when {
            row.actionTarget.item.kind == TodayItemTarget.Kind.TASK -> null
            row.terminalCondition -> SwipeHeader.Action(R.string.condition_met) {
                actions.emit(TodayAction.requestClose(row.taskId, row.title))
            }
            row.steps.all { it.done } -> SwipeHeader.Action(R.string.action_complete) {
                actions.emit(TodayAction.collectReady(row.itemId))
            }
            else -> SwipeHeader.Action(R.string.today_end_day) {
                actions.emit(TodayAction.requestEndDay(row.actionTarget))
            }
        }
        val left = if (row.actionTarget.item.kind == TodayItemTarget.Kind.TASK) null
            else SwipeHeader.Action(R.string.swipe_tomorrow) {
                actions.emit(TodayAction.tomorrow(row.actionTarget, null))
            }
        bind(row.actionTarget.item.key(), palette, right, left)
    }

    fun bindDew(view: DewDotView, on: Boolean, dim: Boolean, palette: DayPalette,
                value: Int, activeOutline: Boolean, enabled: Boolean) {
        val next = DewBinding(on, dim, value, activeOutline, enabled,
            palette.dot, palette.accent, palette.accentText, palette.done,
            palette.motion.dewDurationMs)
        if (dewBindings.put(view, next) == next) return
        view.bind(on, dim, palette, value)
        view.setActiveOutline(activeOutline)
        view.setActionEnabled(enabled)
        view.isEnabled = enabled
    }

    fun bindVessel(view: XpVesselView, model: XpVesselUiModel, palette: DayPalette,
                   summary: String?, compact: Boolean) {
        val next = VesselBinding(model.reward.resultXp, model.reward.baseXp,
            model.done, model.total, model.earnedXp, model.plannedXp, model.ready,
            model.multiplierLabel, model.breakdownLabel, summary, compact,
            palette.ink, palette.ink2, palette.hint, palette.accent, palette.dot, palette.leaf1,
            palette.accentText, palette.light, palette.lightText,
            palette.motion.vesselFillDurationMs, palette.motion.vesselPulseDurationMs)
        if (vesselBindings.put(view, next) == next) return
        view.setCompact(compact)
        view.setPalette(palette)
        view.setSummary(summary)
        view.bindAppearance(model)
    }

    fun releaseDew(view: DewDotView) {
        dewBindings.remove(view)
        view.setOnClickListener(null)
        view.setOnLongClickListener(null)
        view.setActionEnabled(false)
    }

    fun releaseVessel(view: XpVesselView) {
        vesselBindings.remove(view)
        view.setOnClickListener(null)
        view.setOnLongClickListener(null)
        view.isLongClickable = false
        view.isClickable = false
        view.isEnabled = false
    }

    private data class DewBinding(val on: Boolean, val dim: Boolean, val value: Int,
        val active: Boolean, val enabled: Boolean, val dot: Int, val accent: Int,
        val accentText: Int, val done: Int, val duration: Long)

    private data class VesselBinding(val result: Int, val base: Int, val done: Int,
        val total: Int, val earned: Int, val planned: Int, val ready: Boolean,
        val multiplier: String, val breakdown: String, val summary: String?, val compact: Boolean,
        val ink: Int, val ink2: Int, val hint: Int, val accent: Int, val dot: Int, val leaf: Int,
        val accentText: Int, val light: Int, val lightText: Int,
        val fillDuration: Long, val pulseDuration: Long)
}
