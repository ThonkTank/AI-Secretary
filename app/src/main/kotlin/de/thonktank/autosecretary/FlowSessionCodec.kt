package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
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
            val fields = storedFields(form)
            string(form.kind); nullable(form.id); writeInt(fields.size)
            fields.forEach { (key, value) -> string(key); string(value) }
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
            restoreForm(kind, id, fields, current.draft)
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

    // Keep the version-1 checkpoint layout. Only this boundary knows the old wait field keys.
    private fun storedFields(form: FlowEditorForm): Map<String, String> {
        if (form.kind != "step" && form.kind != "cadence") return form.fields
        val wait = requireNotNull(form.waitInput)
        require(form.fields.keys.none { it in WAIT_FIELDS })
        return form.fields + mapOf(
            "duration" to wait.amountText,
            "unit" to wait.unit.millis.toString(),
            "ask" to wait.askOnStart.toString(),
        )
    }

    private fun restoreForm(kind: String, id: String?, stored: Map<String, String>,
                            draft: FlowEditorDraft): FlowEditorForm {
        if (kind != "step" && kind != "cadence") return FlowEditorForm(kind, id, stored)
        val defaults = FlowWaitInput.fromPolicy(id?.let { draft.waits.getValue(it) } ?: FlowDelayPolicy.fixed(0))
        val fields = stored.toMutableMap()
        val amount = fields.remove("duration") ?: defaults.amountText
        val unit = fields.remove("unit")?.let { raw ->
            requireNotNull(FlowWaitUnit.entries.find { it.millis.toString() == raw }) {
                "Unbekannte gespeicherte Wartezeiteinheit"
            }
        } ?: defaults.unit
        val ask = fields.remove("ask")?.let { it == "true" } ?: defaults.askOnStart
        return FlowEditorForm(kind, id, fields, FlowWaitInput(amount, unit, ask))
    }

    private val WAIT_FIELDS = setOf("duration", "unit", "ask")

    fun encodeDraft(draft: FlowEditorDraft) = encode(DRAFT) {
        val fields = draft.toBundle()
        fields.remove("name") // The session head owns each revision's raw title, including after a rename.
        bundle(fields)
    }

    fun readDraft(file: File) = decode(file, DRAFT) { FlowEditorDraft.fromBundle(bundle()) }
}
