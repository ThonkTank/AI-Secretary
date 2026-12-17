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
    fun scrollToKey(activity: MainActivity, key: String) {
        val host = activity.findViewById<View>(R.id.today_compose_host)
            ?: throw AssertionError("Missing Compose list host")
        PresentationAwaiter.await(
            InstrumentationRegistry.getInstrumentation(),
            "Compose list cannot scroll to key: $key",
            {
                val list = findRoot(host)?.semanticsOwner?.rootSemanticsNode?.let(::findList)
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

    // Failure-only snapshot: distinguish mounted/drawn rows from Compose and
    // Android accessibility exposure without changing the measured journey.
    fun describe(activity: MainActivity): String {
        val output = StringBuilder()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val host = activity.findViewById<View>(R.id.today_compose_host)
            val list = host?.let(::findRoot)?.semanticsOwner?.rootSemanticsNode?.let(::findList)
            if (list == null) {
                output.append("no list semantics")
            } else {
                var remaining = 40
                fun visit(node: SemanticsNode) {
                    if (remaining <= 0) return
                    remaining--
                    output.append("\n").append(node.config.getOrNull(SemanticsProperties.TestTag))
                        .append(" desc=").append(node.config.getOrNull(SemanticsProperties.ContentDescription))
                        .append(" click=").append(node.config.getOrNull(SemanticsActions.OnClick) != null)
                        .append(" bounds=").append(node.boundsInRoot)
                    node.children.forEach(::visit)
                }
                visit(list)
            }
        }
        return output.toString()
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
