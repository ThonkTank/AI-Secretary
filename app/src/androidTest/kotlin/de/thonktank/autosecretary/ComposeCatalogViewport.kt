package de.thonktank.autosecretary

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Invoke the existing lazy-list key/index semantics without installing a Compose
 * test clock. The surrounding UIAutomator journey and first-draw measurement
 * must run on the product's real frame clock, including the assistant.
 */
class ComposeCatalogViewport {
    fun scrollToKey(activity: android.app.Activity, key: String) {
        val host = activity.findViewById<View>(R.id.today_compose_host)
            ?: throw AssertionError("Missing Compose list host")
        PresentationAwaiter.await(
            InstrumentationRegistry.getInstrumentation(),
            "Compose list cannot scroll to key: $key",
            {
                val list = findRoot(host)?.semanticsOwner?.unmergedRootSemanticsNode?.let(::findList)
                val index = list?.config?.getOrNull(SemanticsProperties.IndexForKey)?.invoke(key)
                val action = list?.config?.getOrNull(SemanticsActions.ScrollToIndex)?.action
                if (index == null || index < 0 || action == null) false
                else {
                    check(action(index)) { "Compose list rejected key: $key" }
                    true
                }
            },
            host,
        )
    }

    /** Read actual composed positions after UIAutomator actions, independent of overscan. */
    fun firstFullyVisibleRow(activity: MainActivity, prefix: String): Pair<String, Int> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val host = activity.findViewById<View>(R.id.today_compose_host)
        var row: Pair<String, Int>? = null
        PresentationAwaiter.await(instrumentation, "No fully visible $prefix row", {
            val list = findRoot(host)?.semanticsOwner?.unmergedRootSemanticsNode?.let(::findList)
                ?: return@await false
            val window = list.boundsInRoot
            val visible = list.children.filter { it.config.getOrNull(SemanticsProperties.TestTag)
                ?.startsWith("today:row:$prefix") == true }
            val first = visible.firstOrNull {
                val bounds = it.boundsInRoot
                bounds.top > window.top && bounds.bottom < window.bottom && !bounds.isEmpty
            } ?: return@await false
            row = first.config[SemanticsProperties.TestTag] to first.boundsInRoot.top.toInt()
            true
        }, host)
        return checkNotNull(row)
    }

    fun fullyVisibleCount(activity: android.app.Activity): Int {
        val host = activity.findViewById<View>(R.id.today_compose_host)
        val root = checkNotNull(findRoot(host)).semanticsOwner.unmergedRootSemanticsNode
        val list = checkNotNull(findList(root))
        val window = list.boundsInRoot
        return list.children.count { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("today:row:") == true &&
                node.positionInRoot.y >= window.top && node.positionInRoot.y + node.size.height <= window.bottom
        }
    }

    private fun findRoot(view: View): ViewRootForTest? {
        if (view is ViewRootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findRoot(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun findList(node: SemanticsNode): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == "today:list") return node
        for (child in node.children) {
            findList(child)?.let { return it }
        }
        return null
    }
}
