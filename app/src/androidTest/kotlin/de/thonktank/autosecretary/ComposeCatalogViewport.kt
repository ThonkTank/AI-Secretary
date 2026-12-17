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
