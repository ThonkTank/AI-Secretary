package de.thonktank.autosecretary.ui.today

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.ui.leaf.GrainSpec
import de.thonktank.autosecretary.ui.leaf.NativeGrainStrip
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.presentation.today.XpVesselUiModel
import java.util.WeakHashMap

/** Experimental access to existing package-owned graphics; it owns neither actions nor data. */
object PrototypeGraphicViews {
    private val dewBindings = WeakHashMap<DewDotView, DewBinding>()
    private val vesselBindings = WeakHashMap<XpVesselView, VesselBinding>()

    fun createDew(context: Context): DewDotView = DewDotView(context)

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

    fun bindVessel(view: XpVesselView, model: XpVesselUiModel, palette: DayPalette) {
        val next = VesselBinding(model.reward.resultXp, model.reward.baseXp,
            model.done, model.total, model.earnedXp, model.plannedXp, model.ready,
            model.multiplierLabel, model.breakdownLabel,
            palette.ink, palette.ink2, palette.hint, palette.accent, palette.dot, palette.leaf1,
            palette.accentText, palette.light, palette.lightText,
            palette.motion.vesselFillDurationMs, palette.motion.vesselPulseDurationMs)
        if (vesselBindings.put(view, next) == next) return
        view.setCompact(true)
        view.setNumberOnly(true)
        view.setPalette(palette)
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
        val multiplier: String, val breakdown: String,
        val ink: Int, val ink2: Int, val hint: Int, val accent: Int, val dot: Int, val leaf: Int,
        val accentText: Int, val light: Int, val lightText: Int,
        val fillDuration: Long, val pulseDuration: Long)
}


/** Keep the native wait controls, per-run menus and horizontal scrolling on a single sheet. */
@Composable
internal fun FlowChains(chains: List<FlowChainUiModel>, palette: DayPalette,
                       actions: TodayActionSink, rewards: RewardAnchorRegistry?, strip: NativeGrainStrip) {
    AndroidView(factory = { FlowChainStripView(it) },
        modifier = Modifier.fillMaxWidth().then(strip.modifier),
        onRelease = { view ->
            if (rewards != null) view.unregisterRewardAnchors(rewards)
            view.setGrainChanged {}
            strip.view = null
            strip.spec = null
            strip.changed()
        },
        update = { view ->
            if (rewards != null) view.unregisterRewardAnchors(rewards)
            view.bind(chains, palette, actions)
            if (rewards != null) view.registerRewardAnchors(rewards)
            strip.view = view
            strip.spec = GrainSpec.anchors(view.anchors(), view.occlusions())
            view.setGrainChanged(strip::changed)
            strip.changed()
        })
}
