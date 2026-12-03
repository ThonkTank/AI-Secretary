package de.thonktank.autosecretary

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Versioned files containing explicit primitives. */
internal object FlowSessionCodec : EditorSessionCodec() {
    private const val HEAD = 0x464c5348
    private const val DRAFT = 0x464c4452

    fun encodeHead(generation: Long, state: FlowSessionSnapshot) = encode(HEAD) {
        writeLong(generation)
        ref(state.current)
        writeInt(state.history.size)
        state.history.forEach { ref(it) }
        writeInt(state.page)
        writeBoolean(state.form != null)
        state.form?.let { form ->
            string(form.kind); nullable(form.id); writeInt(form.fields.size)
            form.fields.forEach { (key, value) -> string(key); string(value) }
        }
        nullable(state.error); writeBoolean(state.loading); writeBoolean(state.loadFailed)
        nullable(state.loadId); nullable(state.pendingKey); state.pending?.let { ref(it) }; nullable(state.savedTaskId)
    }

    fun readHead(file: File, revision: (String, String) -> FlowSessionRevision) = decode(file, HEAD) {
        fun readRevision() = revision(string(), string())
        val generation = readLong()
        require(generation > 0)
        val current = readRevision()
        val historySize = readInt()
        require(historySize in 0..100)
        val history = List(historySize) { readRevision() }
        val page = readInt()
        require(page in 1..2)
        val form = if (readBoolean()) {
            val kind = string()
            val id = nullable()
            val fieldCount = count()
            val fields = buildMap { repeat(fieldCount) { put(string(), string()) } }
            FlowEditorForm(kind, id, fields)
        } else null
        val error = nullable()
        val loading = readBoolean()
        val loadFailed = readBoolean()
        val loadId = nullable()
        val key = nullable()
        val pending = key?.let { readRevision() }
        generation to FlowSessionSnapshot(current, history, page, form, error, loading, loadFailed,
            loadId, key, pending, nullable())
    }

    fun generation(file: File): Long = DataInputStream(file.inputStream().buffered()).use {
        verifyHeader(it, HEAD)
        it.readLong()
    }

    private fun DataOutputStream.ref(value: FlowSessionRevision) { string(value.id); string(value.draft.name) }

    fun encodeDraft(draft: FlowEditorDraft) = encode(DRAFT) {
        val fields = draft.toBundle()
        fields.remove("name") // The session head owns each revision's raw title, including after a rename.
        bundle(fields)
    }

    fun readDraft(file: File) = decode(file, DRAFT) { FlowEditorDraft.fromBundle(bundle()) }
}
