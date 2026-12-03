package de.thonktank.autosecretary

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Coalesces unsaved edits. A lifecycle or command checkpoint waits for the last submitted edit. */
internal class EditorCheckpointWriter<T : Any>(private val write: (T) -> Unit) {
    private val monitor = Any()
    private var queued: T? = null
    private var writer: Future<*>? = null
    private var running = false
    private var closed = false
    private var failure: IOException? = null

    fun schedule(value: T) {
        synchronized(monitor) {
            check(!closed) { "Editor session closed" }
            queued = value
            if (!running) {
                running = true
                writer = executor.submit(::drain)
            }
        }
    }

    private fun drain() {
        while (true) {
            val next = synchronized(monitor) {
                val item = queued
                queued = null
                if (item == null) {
                    running = false
                    return
                }
                item
            }
            val problem = try {
                write(next)
                null
            } catch (e: Exception) {
                IOException("Entwurf konnte nicht gesichert werden", e)
            }
            synchronized(monitor) { failure = problem }
        }
    }

    /** Waits until previously scheduled edits are durable, or reports the write failure. */
    @Throws(IOException::class)
    fun checkpoint() {
        val job = synchronized(monitor) { writer } ?: return
        try {
            job.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Sichern des Entwurfs unterbrochen", e)
        } catch (e: ExecutionException) {
            throw IOException("Sichern des Entwurfs fehlgeschlagen", e.cause)
        }
        synchronized(monitor) { failure?.let { throw it } }
    }

    @Throws(IOException::class)
    fun close(discardPending: Boolean = false) {
        synchronized(monitor) {
            closed = true
            if (discardPending) queued = null
        }
        checkpoint()
    }

    private companion object {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "editor-checkpoint").apply { isDaemon = true }
        }
    }
}

internal fun replaceEditorCheckpoint(file: File, contents: ByteArray) {
    val temp = File.createTempFile("checkpoint-", ".tmp", file.parentFile)
    try {
        FileOutputStream(temp).use { stream -> stream.write(contents); stream.fd.sync() }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        if (temp.exists() && !temp.delete()) Log.w("EditorCheckpoint", "Unable to remove temporary editor checkpoint")
    }
}
