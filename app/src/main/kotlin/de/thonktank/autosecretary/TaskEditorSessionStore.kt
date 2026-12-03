package de.thonktank.autosecretary

import android.os.Bundle
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

/** One private checkpoint for a wizard session. A restored host can only replace the revision it read. */
internal class TaskEditorSessionStore(root: File, val id: String) {
    private val file = File(root, UUID.fromString(id).also { require(it.toString() == id) }.toString())
    private var revision = 0L
    private val writer = EditorCheckpointWriter<EditorUiState> { state ->
        synchronized(diskLock) {
            requireCurrentRevision()
            write(state.toBundle(), revision + 1)
        }
    }

    private fun write(fields: Bundle, nextRevision: Long) {
        Files.createDirectories(file.parentFile!!.toPath())
        replaceEditorCheckpoint(file, Codec.encodeState(nextRevision, fields))
        revision = nextRevision
    }

    @Throws(IOException::class)
    fun restore(): Bundle = synchronized(diskLock) {
        val (storedRevision, draft) = Codec.readState(file)
        // Advance the revision before handing the draft to its new owner. A previous
        // host may still be finishing a queued write or discard.
        write(draft, storedRevision + 1)
        draft
    }

    /** The matching database receipt makes every revision of this session obsolete. */
    @Throws(IOException::class)
    fun discardCommitted() {
        synchronized(diskLock) { Files.deleteIfExists(file.toPath()) }
    }

    fun schedule(state: EditorUiState) = writer.schedule(state)

    @Throws(IOException::class)
    fun checkpoint() = writer.checkpoint()

    @Throws(IOException::class)
    fun close() = writer.close()

    @Throws(IOException::class)
    fun discard() {
        try {
            writer.close(discardPending = true)
        } catch (failure: IOException) {
            if (Thread.currentThread().isInterrupted) throw failure
        }
        synchronized(diskLock) {
            requireCurrentRevision()
            Files.deleteIfExists(file.toPath())
        }
    }

    private fun requireCurrentRevision() {
        if (revision == 0L && !file.exists()) return
        if (Codec.revision(file) != revision) throw IOException("Der Aufgabenentwurf wurde inzwischen geändert.")
    }

    private object Codec : EditorSessionCodec() {
        private const val KIND = 0x54534B44
        fun encodeState(revision: Long, fields: Bundle) = encode(KIND) {
            writeLong(revision)
            bundle(fields)
        }
        fun readState(file: File) = decode(file, KIND) { readLong() to bundle() }
        fun revision(file: File) = DataInputStream(file.inputStream().buffered()).use {
            verifyHeader(it, KIND)
            it.readLong()
        }
    }

    private companion object { val diskLock = Any() }
}
