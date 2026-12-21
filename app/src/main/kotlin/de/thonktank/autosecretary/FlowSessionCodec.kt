package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowTileGraph
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Versioned files containing explicit primitives. */
internal object FlowSessionCodec : EditorSessionCodec() {
    private const val HEAD = 0x464c5348
    private const val DRAFT = 0x464c4452
    private const val BASELINE = 0x464c424c

    fun encodeHead(generation: Long, state: FlowSessionSnapshot) = encode(HEAD) {
        writeLong(generation)
        ref(state.current)
        writeInt(state.history.size)
        state.history.forEach { ref(it) }
        writeInt(state.page)
        writeBoolean(state.form != null)
        state.form?.let { form ->
            val (kind, fields) = storedForm(form)
            string(kind); nullable(form.id); writeInt(fields.size)
            fields.forEach { (key, value) -> string(key); string(value) }
        }
        nullable(state.error); writeBoolean(state.loading); writeBoolean(state.loadFailed)
        nullable(state.loadId); nullable(state.pendingKey); state.pending?.let { ref(it) }; nullable(state.savedTaskId)
        val baseline = state.current.draft.baseline
        require(state.history.all { it.draft.baseline == baseline }
                && (state.pending == null || state.pending.draft.baseline == baseline))
        // One session owns one loaded boundary, regardless of how many undo revisions it retains.
        state.current.draft.baselineBundle()?.let { writeInt(BASELINE); bundle(it) }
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
        val savedTaskId = nullable()
        // Version-1 sessions end here. Never infer their missing boundary from current data.
        val baseline = if (available() == 0) null else {
            require(readInt() == BASELINE) { "Unbekannter Ausgangsstand" }
            FlowEditorDraft.baselineFromBundle(bundle())
        }
        fun attach(value: FlowSessionRevision) = value.copy(draft = value.draft.withBaseline(baseline))
        generation to FlowSessionSnapshot(attach(current), history.map(::attach), page, form, error, loading, loadFailed,
            loadId, key, pending?.let(::attach), savedTaskId)
    }

    fun generation(file: File): Long = DataInputStream(file.inputStream().buffered()).use {
        verifyHeader(it, HEAD)
        it.readLong()
    }

    private fun DataOutputStream.ref(value: FlowSessionRevision) { string(value.id); string(value.draft.name) }

    // Keep the version-1 checkpoint layout. Form kinds and field keys belong only to this boundary.
    private fun storedForm(form: FlowEditorForm): Pair<String, Map<String, String>> = when (form) {
        is FlowEditorForm.Step -> "step" to buildMap {
            put("name", form.nameText)
            form.daysText?.let { put("days", it) }
            put("duration", form.waitInput.amountText)
            put("unit", form.waitInput.unit.millis.toString())
            put("ask", form.waitInput.askOnStart.toString())
            when (val position = form.position) {
                null -> Unit
                is FlowStepPosition.Relative -> {
                    put("position.action", position.placement.name)
                    put("position.target", position.targetId)
                    put("position.label", position.label)
                    if (position.branch) put("position.branch", "true")
                }
                is FlowStepPosition.Join -> {
                    put("position.action", "JOIN")
                    put("position.target", position.targetId)
                    put("position.label", position.label)
                }
                is FlowStepPosition.After -> {
                    put("position.action", "WIDTH")
                    put("position.label", position.label)
                    position.parents.forEach { put("position.after.$it", "true") }
                }
            }
        }
        is FlowEditorForm.Resource -> "resource" to mapOf(
            "name" to form.nameText,
            "total" to form.totalText,
        )
        is FlowEditorForm.Lease -> "lease" to mapOf(
            "resource" to form.resourceId,
            "quantity" to form.quantityText,
            "from" to form.fromStepId,
            "to" to form.toStepId,
            "afterWait" to form.releaseAfterWait.toString(),
        )
    }

    private fun restoreForm(kind: String, id: String?, stored: Map<String, String>,
                            draft: FlowEditorDraft): FlowEditorForm = when (kind) {
        "step", "cadence" -> restoreStep(id, stored, draft, legacyCadence = kind == "cadence")
        "resource" -> FlowEditorForm.Resource(id, stored.getValue("name"), stored.getValue("total"))
        "lease" -> FlowEditorForm.Lease(id, stored.getValue("resource"), stored.getValue("quantity"),
            stored.getValue("from"), stored.getValue("to"), stored["afterWait"] == "true")
        else -> error("Unbekannte gespeicherte Bearbeitung")
    }

    private fun restoreStep(id: String?, stored: Map<String, String>, draft: FlowEditorDraft,
                            legacyCadence: Boolean): FlowEditorForm.Step {
        val defaults = FlowEditorForm.Step.open(draft, id)
        val unit = stored["unit"]?.let { raw ->
            requireNotNull(FlowWaitUnit.entries.find { it.millis.toString() == raw }) {
                "Unbekannte gespeicherte Wartezeiteinheit"
            }
        } ?: defaults.waitInput.unit
        val position = restorePosition(stored, draft)
        // Old cadence forms and unpositioned steps were completed from the current draft by the
        // ViewModel. A positioned step deliberately omits days when it stops being a root.
        val days = stored["days"] ?: if (position == null || legacyCadence) defaults.daysText else null
        return FlowEditorForm.Step(id, stored["name"] ?: defaults.nameText,
            FlowWaitInput(stored["duration"] ?: defaults.waitInput.amountText, unit,
                stored["ask"]?.let { it == "true" } ?: defaults.waitInput.askOnStart),
            days, position)
    }

    private fun restorePosition(stored: Map<String, String>, draft: FlowEditorDraft): FlowStepPosition? {
        val action = stored["position.action"] ?: return null
        val label = stored.getValue("position.label")
        return when (action) {
            "JOIN" -> FlowStepPosition.Join(stored.getValue("position.target"), label)
            "WIDTH" -> FlowStepPosition.After(
                draft.graph.stepIds.filter { "position.after.$it" in stored }, label)
            else -> FlowStepPosition.Relative(stored.getValue("position.target"),
                FlowTileGraph.Placement.valueOf(action), stored["position.branch"] == "true", label)
        }
    }

    fun encodeDraft(draft: FlowEditorDraft) = encode(DRAFT) {
        val fields = draft.toBundle()
        fields.remove("name") // The session head owns each revision's raw title, including after a rename.
        fields.remove("baseline") // Shared once by all structural revisions in the session head.
        bundle(fields)
    }

    fun readDraft(file: File) = decode(file, DRAFT) { FlowEditorDraft.fromBundle(bundle()) }
}
