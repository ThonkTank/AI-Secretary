package de.thonktank.autosecretary.presentation.observable

import java.io.Closeable
import java.util.concurrent.CancellationException
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

fun interface LatestRead<I, O> {
    fun read(input: I): O
}

fun interface LatestReadPublication<O> {
    fun publish(value: O)
}

fun interface LatestReadFailure {
    fun fail(error: Throwable)
}

fun interface LatestReadPreparation<I> {
    fun prepare(input: I)
}

/**
 * Only an empty-to-pending transition wakes collectLatest. Until the worker actually starts
 * preparation, later changes join that request, even while the previous write is finishing.
 * Taking it atomically opens the next batch. Its signal can cancel the read, never the write.
 */
private fun <I : Any> Flow<I>.batches(merge: (I, I) -> I): Flow<() -> I> = channelFlow {
    val pending = AtomicReference<I?>(null)
    collect { next ->
        val previous = pending.getAndUpdate { old -> if (old == null) next else merge(old, next) }
        if (previous == null) send { checkNotNull(pending.getAndSet(null)) }
    }
}

/** Runs synchronous reads interruptibly and guarantees that only the latest result is published. */
class LatestReadPipeline<I : Any, O> @JvmOverloads constructor(
    inputs: Flow<I>,
    read: LatestRead<I, O>,
    publish: LatestReadPublication<O>,
    failure: LatestReadFailure,
    readDispatcher: CoroutineDispatcher = Dispatchers.IO,
    collectionDispatcher: CoroutineDispatcher = Dispatchers.Default,
    preparation: LatestReadPreparation<I>? = null,
    merge: ((I, I) -> I)? = null,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + collectionDispatcher)
    private val collection = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        val requests = if (merge == null) inputs.map { value -> { value } } else inputs.batches(merge)
        requests.collectLatest { take ->
            try {
                val input = if (preparation == null) take() else {
                    withContext(NonCancellable + readDispatcher) {
                        take().also(preparation::prepare)
                    }
                }
                ensureActive()
                val result = runInterruptible(readDispatcher) { read.read(input) }
                ensureActive()
                publish.publish(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                failure.fail(error)
            }
        }
    }

    override fun close() {
        scope.cancel()
    }

    internal suspend fun awaitStopped() {
        collection.join()
    }

    companion object {
        /** Executors remain caller-owned. Only refresh requests with an explicit merge rule may join. */
        @JvmStatic
        @JvmOverloads
        fun <I : Any, O> prepared(
            inputs: Flow<I>,
            preparationExecutor: Executor,
            collectionExecutor: Executor? = null,
            preparation: LatestReadPreparation<I>,
            read: LatestRead<I, O>,
            publish: LatestReadPublication<O>,
            failure: LatestReadFailure,
            merge: ((I, I) -> I)? = null,
        ): LatestReadPipeline<I, O> = LatestReadPipeline(
            inputs, read, publish, failure, preparationExecutor.asCoroutineDispatcher(),
            collectionExecutor?.asCoroutineDispatcher() ?: Dispatchers.Default,
            preparation, merge,
        )

        @JvmStatic
        fun <I : Any, O> reading(
            inputs: Flow<I>,
            executor: Executor,
            collectionExecutor: Executor?,
            read: LatestRead<I, O>,
            publish: LatestReadPublication<O>,
            failure: LatestReadFailure,
        ): LatestReadPipeline<I, O> = LatestReadPipeline(
            inputs, read, publish, failure, executor.asCoroutineDispatcher(),
            collectionExecutor?.asCoroutineDispatcher() ?: Dispatchers.Default,
        )
    }
}
