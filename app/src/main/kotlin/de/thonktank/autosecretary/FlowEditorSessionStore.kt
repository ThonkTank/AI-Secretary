package de.thonktank.autosecretary

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

/** A structural edit gets a new identity. A title change keeps the identity and changes only the title. */
data class FlowSessionRevision(val id: String, val draft: FlowEditorDraft) {
    companion object {
        fun fresh(draft: FlowEditorDraft) = FlowSessionRevision(UUID.randomUUID().toString(), draft)
    }
}

data class FlowSessionSnapshot(
    val current: FlowSessionRevision,
    val history: List<FlowSessionRevision> = emptyList(),
    val page: Int = 1,
    val form: FlowEditorForm? = null,
    val error: String? = null,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val loadId: String? = null,
    val pendingKey: String? = null,
    val pending: FlowSessionRevision? = null,
    val savedTaskId: String? = null,
) {
    init {
        require(history.size <= 100)
        require((pendingKey == null) == (pending == null))
    }
}

/** App-private recovery for a single editor. Only the session id crosses the Activity boundary. */
class FlowEditorSessionStore internal constructor(root: File, sessionId: String) {
    constructor(context: Context, sessionId: String) : this(File(context.noBackupFilesDir, "flow-editor"), sessionId)

    private val directory = File(root, canonicalSessionId(sessionId))
    private val head = File(directory, "head")
    private val writer = EditorCheckpointWriter<FlowSessionSnapshot> { synchronized(diskLock) { write(it) } }

    // Accessed only under diskLock. Generation prevents an old host from replacing a newer head.
    private var generation = 0L
    private var unreadableHead = false
    private val stored = mutableSetOf<String>()

    /** Enqueues immutable state. Rapid input can replace a write that has not started yet. */
    fun schedule(snapshot: FlowSessionSnapshot) {
        // Typed forms contain immutable values; staged parent IDs are copied by FlowStepPosition.After.
        val captured = snapshot.copy(history = snapshot.history.toList())
        writer.schedule(captured)
    }

    @Throws(IOException::class)
    fun checkpoint() = writer.checkpoint()

    /** Reads an existing session. Missing or unreadable data must never become an editable empty draft. */
    @Throws(IOException::class)
    fun restore(): FlowSessionSnapshot {
        checkpoint()
        return synchronized(diskLock) {
            val revisions = mutableMapOf<String, FlowEditorDraft>()
            unreadableHead = false
            val (version, state) = try {
                FlowSessionCodec.readHead(head) { id, title ->
                    val structure = revisions.getOrPut(id) { FlowSessionCodec.readDraft(revisionFile(id)) }
                    FlowSessionRevision(id, structure.rename(title))
                }
            } catch (failure: IOException) {
                // Remember which head failed. Explicit discard must also respect a later repair.
                generation = try {
                    diskGeneration()
                } catch (_: IOException) {
                    unreadableHead = true
                    0L
                }
                throw failure
            }
            // Claim the validated session under diskLock before exposing it. An old host can
            // still have a queued write or discard, even before this host's first edit.
            generation = version
            publishHead(state)
            stored.clear()
            stored += revisions.keys
            state
        }
    }

    /** Finishes queued work without deleting data during rotation or host destruction. */
    @Throws(IOException::class)
    fun close() {
        writer.close()
    }

    /** Explicit discard or acknowledged completion. A failed write may also be explicitly discarded. */
    @Throws(IOException::class)
    fun discard() {
        try {
            writer.close(discardPending = true)
        } catch (e: IOException) {
            if (Thread.currentThread().isInterrupted) throw e
        }
        synchronized(diskLock) {
            if (!directory.exists()) return
            if (head.exists()) checkOwner(allowUnreadableHead = unreadableHead)
            if (!directory.deleteRecursively()) throw IOException("Ablaufentwurf konnte nicht verworfen werden")
            stored.clear()
        }
    }

    private fun write(state: FlowSessionSnapshot) {
        Files.createDirectories(directory.toPath())
        checkOwner()
        val retained = mutableSetOf<String>()
        fun retain(revision: FlowSessionRevision) {
            if (!retained.add(revision.id) || revision.id in stored) return
            replaceEditorCheckpoint(revisionFile(revision.id), FlowSessionCodec.encodeDraft(revision.draft))
            stored += revision.id
        }
        retain(state.current)
        state.history.forEach(::retain)
        state.pending?.let(::retain)
        publishHead(state)
        // The new head no longer needs these undo steps. A cleanup failure leaves a harmless orphan.
        val unused = stored - retained
        for (id in unused) {
            val file = revisionFile(id)
            if (file.delete() || !file.exists()) stored.remove(id)
            else Log.w("FlowEditor", "Unable to remove unused editor revision")
        }
    }

    private fun publishHead(state: FlowSessionSnapshot) {
        if (generation == Long.MAX_VALUE) throw IOException("Ungültige Entwurfsversion")
        val next = generation + 1
        replaceEditorCheckpoint(head, FlowSessionCodec.encodeHead(next, state))
        generation = next
    }

    private fun diskGeneration() = if (head.exists()) FlowSessionCodec.generation(head) else 0L

    private fun checkOwner(allowUnreadableHead: Boolean = false) {
        val onDisk = try {
            diskGeneration()
        } catch (failure: IOException) {
            if (allowUnreadableHead) return
            throw failure
        }
        if (onDisk != generation) throw IOException("Ablaufentwurf wurde von einer anderen Sitzung geändert")
    }

    private fun revisionFile(id: String) = File(directory, "${canonicalSessionId(id)}.draft")

    companion object {
        private val diskLock = Any()
        internal fun canonicalSessionId(value: String): String {
            require(UUID.fromString(value).toString() == value) { "Ungültige Entwurfskennung" }
            return value
        }
    }
}
