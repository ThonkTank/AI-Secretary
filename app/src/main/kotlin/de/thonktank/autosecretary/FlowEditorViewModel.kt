package de.thonktank.autosecretary

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import de.thonktank.autosecretary.domain.model.FlowGraphEditProblem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

data class FlowEditorState(
    val draft: FlowEditorDraft,
    val page: Int = 1,
    val form: FlowEditorForm? = null,
    val error: String? = null,
    val canUndo: Boolean = false,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val saving: Boolean = false,
    val savePending: Boolean = false,
    val savedTaskId: String? = null,
    val restoringSession: Boolean = false,
) {
    val canDiscard: Boolean get() = !restoringSession && !saving && !savePending
}

/** Owns the complete unsaved editor, including open forms and undo across process recreation. */
class FlowEditorViewModel(
    context: Context,
    initial: FlowEditorDraft,
    private val savedState: SavedStateHandle,
    private val gateway: FlowEditorGateway? = null,
    private val worker: ExecutorService? = gateway?.let { Executors.newSingleThreadExecutor() },
    initialLoadId: String? = initial.taskId,
) : ViewModel() {
    private var revision = FlowSessionRevision.fresh(initial)
    private val history = mutableListOf<FlowSessionRevision>()
    private val mutableState = MutableStateFlow(FlowEditorState(initial))
    val state: StateFlow<FlowEditorState> = mutableState
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var loadId: String? = initialLoadId
    private var pendingKey: String? = null
    private var pending: FlowSessionRevision? = null
    private var restored = savedState.get<Bundle>(KEY)
    private val originalId = restored?.getString("sessionId")
    private val sessionId = originalId?.takeIf { raw ->
        runCatching { UUID.fromString(raw).toString() == raw }.getOrDefault(false)
    } ?: UUID.randomUUID().toString()
    private val session = FlowEditorSessionStore(context.applicationContext, sessionId)
    private var recovering = restored != null


    init {
        if (restored == null) {
            rememberSession()
            if (gateway != null) load() else persist()
        } else recover()
    }

    private fun recover() {
        val source = requireNotNull(restored)
        mutableState.value = state.value.copy(loading = true, restoringSession = true, loadFailed = false, error = null)
        fun read(): FlowSessionSnapshot {
            require(sessionId == originalId && source.getInt("version") == 1) { "Unbekannte Entwurfsversion" }
            return session.restore()
        }
        fun apply(result: Result<FlowSessionSnapshot>) {
            if (closed) return
            result.onSuccess { saved ->
                revision = saved.current
                history.clear()
                history.addAll(saved.history)
                loadId = saved.loadId
                pendingKey = saved.pendingKey
                pending = saved.pending
                recovering = false
                restored = null
                rememberSession()
                mutableState.value = FlowEditorState(revision.draft, saved.page, saved.form, saved.error,
                    history.isNotEmpty(), loading = saved.loading, loadFailed = saved.loadFailed,
                    savePending = pendingKey != null, savedTaskId = saved.savedTaskId)
                if (gateway != null && saved.savedTaskId == null) {
                    if (pendingKey != null) performSave() else if (saved.loading) load()
                }
            }.onFailure { error ->
                Log.e("FlowEditor", "Unable to recover draft", error)
                mutableState.value = state.value.copy(loading = false, restoringSession = false, loadFailed = true,
                    error = "Der Entwurf konnte nicht wiederhergestellt werden.")
            }
        }
        if (worker == null) apply(runCatching { read() })
        else {
            worker.execute {
                val result = runCatching { read() }
                main.post { apply(result) }
            }
        }
    }

    private fun rememberSession() {
        savedState[KEY] = Bundle().apply { putInt("version", 1); putString("sessionId", sessionId) }
    }

    fun rename(value: String) {
        if (!canEdit()) return
        revision = revision.copy(draft = revision.draft.rename(value))
        publish(state.value.copy(draft = revision.draft))
    }

    fun openStep(id: String?) {
        if (!canEdit()) return
        open(stepForm(id))
    }

    private fun stepForm(id: String?) = FlowEditorForm.Step.open(revision.draft, id)

    fun openResource(id: String?) {
        if (!canEdit()) return
        val resource = id?.let { state.value.draft.capacities.resource(it) }
        open(FlowEditorForm.Resource(id, resource?.name.orEmpty(), (resource?.capacity ?: 1).toString()))
    }

    fun openLease(id: String? = null) {
        if (!canEdit()) return
        val draft = state.value.draft
        if (draft.steps.isEmpty() || draft.capacities.resources.isEmpty()) return
        val lease = draft.capacities.leases.find { it.key == id }
        open(FlowEditorForm.Lease(id,
            lease?.resourceKey ?: draft.capacities.resources.first().key,
            (lease?.units ?: 1).toString(),
            lease?.acquireStepId ?: draft.steps.first().id,
            lease?.releaseStepId ?: draft.steps.last().id,
            draft.releaseAfterWait[id] == true,
        ))
    }

    fun stageStepPosition(position: FlowStepPosition) {
        if (!canEdit()) return
        val form = state.value.form as? FlowEditorForm.Step ?: return
        val source = form.id ?: return
        val draft = state.value.draft
        val days = if (source in position.applyTo(draft.graph, source).roots())
            form.daysText ?: (draft.step(source).intervalDays ?: 1).toString() else null
        publish(state.value.copy(form = form.copy(position = position, daysText = days), error = null))
    }

    fun changeStepName(value: String) = changeForm<FlowEditorForm.Step> { it.copy(nameText = value) }
    fun changeStepDays(value: String) = changeForm<FlowEditorForm.Step> {
        if (it.daysText == null) it else it.copy(daysText = value)
    }
    fun changeResourceName(value: String) = changeForm<FlowEditorForm.Resource> { it.copy(nameText = value) }
    fun changeResourceTotal(value: String) = changeForm<FlowEditorForm.Resource> { it.copy(totalText = value) }
    fun changeLeaseResource(value: String) = changeForm<FlowEditorForm.Lease> { it.copy(resourceId = value) }
    fun changeLeaseQuantity(value: String) = changeForm<FlowEditorForm.Lease> { it.copy(quantityText = value) }
    fun changeLeaseFrom(value: String) = changeForm<FlowEditorForm.Lease> { it.copy(fromStepId = value) }
    fun changeLeaseTo(value: String) = changeForm<FlowEditorForm.Lease> { it.copy(toStepId = value) }
    fun changeReleaseAfterWait(value: Boolean) = changeForm<FlowEditorForm.Lease> { it.copy(releaseAfterWait = value) }

    private inline fun <reified T : FlowEditorForm> changeForm(change: (T) -> T) {
        if (!canEdit()) return
        val form = state.value.form as? T ?: return
        publish(state.value.copy(form = change(form), error = null))
    }

    fun changeWaitAmount(value: String) = changeWait { it.copy(amountText = value) }
    fun changeWaitUnit(value: FlowWaitUnit) = changeWait { it.copy(unit = value) }
    fun changeAskOnStart(value: Boolean) = changeWait { it.copy(askOnStart = value) }

    private fun changeWait(change: (FlowWaitInput) -> FlowWaitInput) =
        changeForm<FlowEditorForm.Step> { it.copy(waitInput = change(it.waitInput)) }

    fun closeForm() { if (canEdit()) publish(state.value.copy(form = null, error = null)) }

    fun submitForm() = guarded {
        val form = state.value.form ?: return@guarded
        val draft = state.value.draft
        val next = when (form) {
            is FlowEditorForm.Step -> applyStepForm(draft, form)
            is FlowEditorForm.Resource -> draft.withCapacities(if (form.id == null)
                draft.capacities.addResource(form.nameText, form.totalText.toInt())
                else draft.capacities.updateResource(form.id, form.nameText, form.totalText.toInt()))
            is FlowEditorForm.Lease -> {
                require(draft.graph.reaches(form.fromStepId, form.toStepId)) {
                    "Freigabe muss am selben oder einem folgenden Schritt liegen"
                }
                val quantity = form.quantityText.toInt()
                require(quantity in 1..draft.capacities.resource(form.resourceId).capacity) {
                    "Benötigte Menge überschreitet die Kapazität"
                }
                val capacities = if (form.id == null) draft.capacities.addLease(
                    form.resourceId, form.fromStepId, form.toStepId, quantity)
                else draft.capacities.updateLease(form.id, form.resourceId, form.fromStepId, form.toStepId, quantity)
                val leaseId = form.id ?: capacities.leases.last().key
                draft.withCapacities(capacities).releaseAfter(leaseId, form.releaseAfterWait)
            }
        }
        commit(next)
    }

    private fun applyStepForm(draft: FlowEditorDraft, form: FlowEditorForm.Step): FlowEditorDraft {
        val previous = form.id?.let { draft.waits.getValue(it) }
        val wait = form.waitInput.toPolicy(previous)
        val edited = if (form.id == null) draft.appendStep(form.nameText, wait)
            else draft.editStep(form.id, form.nameText, wait)
        val id = form.id ?: edited.steps.last().id
        val positioned = form.position?.let { edited.withGraph(it.applyTo(edited.graph, id)) } ?: edited
        val days = form.daysText
        return if (days == null || id !in positioned.graph.roots()) positioned else {
            val interval = days.toIntOrNull()
            require(interval != null && interval >= 1) { "Startrhythmus in ganzen Tagen ab 1 eingeben" }
            if (interval == (edited.step(id).intervalDays ?: 1)) positioned else positioned.cadence(id, interval)
        }
    }

    fun place(source: String, target: String, placement: FlowTileGraph.Placement, branch: Boolean = false) = guarded {
        commit(state.value.draft.withGraph(state.value.draft.graph.place(source, target, placement, branch)))
    }

    fun join(ends: List<String>, successor: String) = guarded {
        commit(state.value.draft.withGraph(state.value.draft.graph.join(ends, successor)))
    }

    /** Pointer, resize and accessible actions commit the very graph shown in their preview. */
    fun arrange(graph: FlowTileGraph) = guarded {
        commit(state.value.draft.withGraph(graph))
    }

    fun undo() {
        if (!canEdit()) return
        if (history.isEmpty()) return
        revision = history.removeAt(history.lastIndex)
        publish(state.value.copy(draft = revision.draft, form = null,
            error = null, canUndo = history.isNotEmpty()))
    }

    fun next() {
        if (!canEdit()) return
        if (state.value.draft.name.isBlank() || state.value.draft.steps.isEmpty()) {
            publish(state.value.copy(error = "Ablaufname und mindestens einen Schritt ergänzen"))
        } else publish(state.value.copy(page = 2, form = null, error = null))
    }

    fun back() { if (canEdit()) publish(state.value.copy(page = 1, form = null, error = null)) }

    fun prepareSave(): Boolean {
        if (!canEdit() || state.value.form != null) return false
        return try {
            state.value.draft.validateForSave()
            true
        } catch (problem: FlowEditorDraft.Problem) {
            when (problem.kind) {
                "name" -> back()
                "step" -> { back(); openStep(problem.elementId) }
                "resource" -> { publish(state.value.copy(page = 2)); openResource(problem.elementId) }
                "lease" -> { publish(state.value.copy(page = 2)); openLease(problem.elementId) }
            }
            publish(state.value.copy(error = problem.message))
            false
        }
    }

    fun save() {
        if (gateway == null || !prepareSave()) return
        pendingKey = UUID.randomUUID().toString()
        pending = revision
        performSave()
    }

    fun retrySave() { if (!closed && !state.value.saving && pendingKey != null) performSave() }
    fun retryLoad() {
        if (!closed && state.value.loadFailed && !state.value.loading) {
            if (recovering) recover() else load()
        }
    }

    private fun load() {
        val store = gateway ?: return
        publish(state.value.copy(loading = true, loadFailed = false, error = null))
        worker!!.execute {
            try {
                val loaded = store.load(loadId)
                main.post {
                    if (!closed) {
                        revision = FlowSessionRevision.fresh(loaded)
                        publish(state.value.copy(draft = loaded, loading = false, error = null))
                    }
                }
            } catch (failure: Exception) {
                Log.e("FlowEditor", "Unable to load flow draft", failure)
                main.post { if (!closed) publish(state.value.copy(loading = false, loadFailed = true,
                    error = "Ablauf konnte nicht geladen werden. Deine gespeicherten Daten bleiben unverändert.")) }
            }
        }
    }

    private fun performSave() {
        val store = gateway ?: return
        val key = pendingKey ?: return
        val draft = pending?.draft ?: return
        publish(state.value.copy(saving = true, savePending = true, error = null))
        worker!!.execute {
            try {
                session.checkpoint()
                val id = store.save(draft, key)
                main.post {
                    if (!closed) {
                        pendingKey = null; pending = null
                        publish(state.value.copy(saving = false, savePending = false, savedTaskId = id, error = null))
                    }
                }
            } catch (failure: Exception) {
                Log.e("FlowEditor", "Unable to complete flow save", failure)
                main.post {
                    if (!closed) {
                        if (failure is IllegalArgumentException) {
                            // Validation failed inside the save transaction, so no write committed.
                            pendingKey = null; pending = null
                            publish(state.value.copy(saving = false, savePending = false))
                            if (failure is FlowGraphEditProblem) when (failure.kind) {
                                "step" -> { back(); openStep(failure.key) }
                                "resource" -> { publish(state.value.copy(page = 2)); openResource(failure.key) }
                                "lease" -> { publish(state.value.copy(page = 2)); openLease(failure.key) }
                            }
                            publish(state.value.copy(error = failure.message ?: "Eingabe prüfen"))
                        } else publish(state.value.copy(saving = false,
                            error = "Speichern konnte nicht abgeschlossen werden. Deine Eingaben bleiben erhalten."))
                    }
                }
            }
        }
    }

    private fun canEdit() = !closed && !state.value.loading && !state.value.loadFailed &&
        !state.value.saving && !state.value.savePending && state.value.savedTaskId == null

    override fun onCleared() {
        closed = true
        worker?.shutdownNow()
        main.removeCallbacksAndMessages(null)
        try {
            session.close()
        } catch (failure: java.io.IOException) {
            Log.e("FlowEditor", "Unable to finish draft writes", failure)
        }
    }

    private fun open(form: FlowEditorForm) = publish(state.value.copy(form = form, error = null))
    private fun commit(draft: FlowEditorDraft) {
        history.add(revision)
        revision = FlowSessionRevision.fresh(draft)
        if (history.size > 100) history.removeAt(0)
        publish(state.value.copy(draft = draft, form = null, error = null, canUndo = true))
    }
    private fun guarded(action: () -> Unit) {
        if (!canEdit()) return
        try { action() } catch (invalid: IllegalArgumentException) {
            publish(state.value.copy(error = invalid.message ?: "Eingabe prüfen"))
        } catch (_: ArithmeticException) {
            publish(state.value.copy(error = "Gültige Wartezeit zwischen 0 und 30 Tagen eingeben"))
        }
    }
    private fun publish(value: FlowEditorState) { mutableState.value = value; persist() }
    private fun persist() {
        val value = state.value
        session.schedule(FlowSessionSnapshot(revision, history.toList(), value.page, value.form,
            value.error, value.loading, value.loadFailed, loadId, pendingKey, pending, value.savedTaskId))
    }

    fun checkpoint() {
        if (closed) return
        if (recovering) return
        try {
            persist()
            session.checkpoint()
        } catch (failure: java.io.IOException) {
            Log.e("FlowEditor", "Unable to checkpoint editor", failure)
            mutableState.value = state.value.copy(error = "Der Entwurf konnte nicht gesichert werden.")
        }
    }

    fun discardSession(): Boolean {
        if (closed || !state.value.canDiscard) return false
        closed = true
        try {
            session.discard()
        } catch (failure: java.io.IOException) {
            Log.e("FlowEditor", "Unable to remove editor session", failure)
        }
        savedState.remove<Bundle>(KEY)
        return true
    }

    companion object {
        private const val KEY = "flow_tile_editor"
    }
}
