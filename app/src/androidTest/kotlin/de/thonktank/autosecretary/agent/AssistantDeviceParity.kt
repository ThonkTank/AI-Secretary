package de.thonktank.autosecretary.agent

import android.content.Context
import android.os.SystemClock
import android.util.Log
import de.thonktank.autosecretary.AssistantParityScenario
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit long run on an isolated pair of test databases, using the installed weights. */
object AssistantDeviceParity {
    @JvmStatic fun run(context: Context) {
        AssistantParityScenario().verify { lookup, clock, input ->
            val start = SystemClock.elapsedRealtime()
            val question = AgentConversationStore.Message("batch", 1, "user", input, 0)
            val inference = BundledAssistant(context, lookup, clock)
            requireNotNull(inference.review(listOf(question), null, AtomicBoolean()) { done, total ->
                Log.i("AssistantParity", "$done/$total sections after ${SystemClock.elapsedRealtime() - start} ms")
            })
        }
    }
}
