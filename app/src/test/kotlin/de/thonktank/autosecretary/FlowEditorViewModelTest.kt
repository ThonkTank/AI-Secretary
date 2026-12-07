package de.thonktank.autosecretary

import android.os.Bundle
import android.os.Parcel
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.SavedStateHandle
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlowEditorViewModelTest {

    @Test fun dialogAppendsStepsAndUndoRestoresThePreviousWholeDraft() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Stapel"), SavedStateHandle())
        listOf("A", "B", "D").forEach { name ->
            vm.openStep(null); vm.field("name", name); vm.submitForm()
        }
        val initial = vm.state.value.draft
        val ids = initial.graph.stepIds
        assertEquals(listOf(ids[0]), initial.graph.predecessors(ids[1]))
        assertEquals(listOf(ids[1]), initial.graph.predecessors(ids[2]))
        vm.openStep(null); vm.field("name", "C"); vm.submitForm()
        val c = vm.state.value.draft.steps.last().id
        vm.place(c, ids[1], FlowTileGraph.Placement.RIGHT)
        assertEquals(setOf(ids[1], c), vm.state.value.draft.graph.predecessors(ids[2]).toSet())
        val wide = vm.state.value.draft.graph
        vm.arrange(wide.after(ids[2], listOf(ids[1])))
        assertEquals(listOf(ids[1]), vm.state.value.draft.graph.predecessors(ids[2]))
        vm.undo()
        assertEquals(wide.links, vm.state.value.draft.graph.links)
        assertEquals(initial.waits, vm.state.value.draft.waits.filterKeys { it != c })
    }
    @Test fun firstStepFormSavesCadenceAndWaitTogether() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty(), SavedStateHandle())
        vm.openStep(null)
        val form = requireNotNull(vm.state.value.form)
        assertEquals("", form.fields["name"])
        assertEquals("1", form.fields["days"])
        assertEquals(FlowWaitInput("0", FlowWaitUnit.MINUTES, false), form.waitInput)
        vm.field("name", "Waschen"); vm.changeWaitAmount("2"); vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true); vm.field("days", "5"); vm.submitForm()
        val draft = vm.state.value.draft
        assertNull(vm.state.value.form)
        assertEquals(5, draft.steps.single().intervalDays)
        assertEquals(7_200_000L, draft.waits.getValue(draft.steps.single().id).defaultDelayMillis)
        assertEquals(FlowDelayPolicy.Mode.REMEMBER_LAST, draft.waits.getValue(draft.steps.single().id).mode)
        vm.undo(); assertTrue(vm.state.value.draft.steps.isEmpty())
    }

    @Test fun invalidCadenceAndCancelledJoinKeepTheWholeDraftUntilSaved() {
        val draft = FlowEditorDraft.empty().addStep("A", FlowDelayPolicy.fixed(0))
            .addStep("B", FlowDelayPolicy.fixed(0))
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), draft, SavedStateHandle())
        val (source, target) = draft.graph.stepIds
        vm.openStep(source)
        vm.field("name", "Start")
        vm.changeWaitAmount("2")
        vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true)
        vm.field("days", "0")
        vm.stageStepPosition("JOIN", "B als gemeinsamen Folgeschritt", target)
        vm.submitForm()
        assertNotNull(vm.state.value.error)
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.closeForm()
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.openStep(source)
        assertEquals("A", vm.state.value.form!!.fields["name"])
        assertEquals(FlowWaitInput("0", FlowWaitUnit.MINUTES, false), vm.state.value.form!!.waitInput)
        vm.field("name", "Start")
        vm.changeWaitAmount("2")
        vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true)
        vm.field("days", "5")
        vm.stageStepPosition("JOIN", "B als gemeinsamen Folgeschritt", target)
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.submitForm()
        assertEquals("Start", vm.state.value.draft.step(source).text)
        assertEquals(FlowDelayPolicy.rememberLast(7_200_000L), vm.state.value.draft.waits.getValue(source))
        assertEquals(listOf(source), vm.state.value.draft.graph.predecessors(target))
        assertEquals(5, vm.state.value.draft.step(source).intervalDays)
        vm.openStep(target)
        assertFalse("days" in vm.state.value.form!!.fields)
        vm.undo()
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun formHistoryAndCapacityDraftSurviveActualParcelRoundTrip() {
        val saved = SavedStateHandle()
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Wäsche"), saved)
        vm.openStep(null); vm.field("name", "Waschen"); vm.submitForm()
        vm.next(); vm.openResource(null); vm.field("name", "Maschine"); vm.submitForm()
        vm.openStep(vm.state.value.draft.steps.single().id); vm.field("name", "Buntwäsche")
        vm.checkpoint()
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(saved.get<Bundle>("flow_tile_editor"))
            assertTrue(parcel.dataSize() < 4096)
            parcel.setDataPosition(0)
            val copy = parcel.readBundle(javaClass.classLoader)
            val restored = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty(), SavedStateHandle(mapOf("flow_tile_editor" to copy)))
            assertEquals(2, restored.state.value.page)
            assertEquals("Buntwäsche", restored.state.value.form!!.fields["name"])
            assertEquals("Maschine", restored.state.value.draft.capacities.resources.single().name)
            restored.closeForm(); assertEquals("Waschen", restored.state.value.draft.steps.single().text)
            restored.undo(); assertTrue(restored.state.value.draft.capacities.resources.isEmpty())
            assertEquals("Wäsche", restored.state.value.draft.name)
        } finally { parcel.recycle() }
    }

    @Test fun invalidTimeDoesNotCommitAndSubMinuteTimeCanBeEdited() {
        val initial = FlowEditorDraft.empty().addStep("Test", FlowDelayPolicy.fixed(1234L))
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        vm.openStep(initial.steps.single().id); vm.submitForm()
        assertEquals(1234L, vm.state.value.draft.waits.values.single().defaultDelayMillis)
        vm.undo()
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.openStep(initial.steps.single().id)
        vm.field("name", "Geändert")
        vm.field("days", "5")
        vm.changeWaitAmount("-1")
        vm.submitForm()
        assertNotNull(vm.state.value.error); assertNotNull(vm.state.value.form)
        assertEquals("-1", vm.state.value.form!!.waitInput!!.amountText)
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.closeForm()
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun waitActionsIgnoreClosedAndNonStepForms() {
        val initial = FlowEditorDraft.empty().addStep("Waschen", FlowDelayPolicy.fixed(60_000L))
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        val closed = vm.state.value
        vm.changeWaitAmount("2"); vm.changeWaitUnit(FlowWaitUnit.HOURS); vm.changeAskOnStart(true)
        assertSame(closed, vm.state.value)

        vm.openResource(null)
        vm.field("name", "Maschine")
        val resource = vm.state.value
        vm.changeWaitAmount("2"); vm.changeWaitUnit(FlowWaitUnit.HOURS); vm.changeAskOnStart(true)
        assertSame(resource, vm.state.value)
        assertNull(vm.state.value.form!!.waitInput)
        assertEquals("Maschine", vm.state.value.form!!.fields["name"])
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun capacitiesCanBeAcquiredAndReleasedAtTheSameStepAfterItsWait() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Waschen")
            .addStep("Waschen", FlowDelayPolicy.fixed(7_200_000L)), SavedStateHandle())
        vm.next(); vm.openResource(null); vm.field("name", "Maschine"); vm.submitForm()
        vm.openLease(); vm.field("afterWait", "true"); vm.submitForm()
        assertNull(vm.state.value.error)
        val lease = vm.state.value.draft.capacities.leases.single()
        assertEquals(lease.acquireStepId, lease.releaseStepId)
        assertTrue(vm.state.value.draft.releaseAfterWait.getValue(lease.key))
    }

    @Test fun accessibleMoveAndUndoUseTheSameTopologyOperation() {
        val initial = FlowEditorDraft.empty().addStep("A", FlowDelayPolicy.fixed(0))
            .addStep("B", FlowDelayPolicy.fixed(0))
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        vm.place(initial.steps[1].id, initial.steps[0].id, FlowTileGraph.Placement.AFTER)
        assertEquals(1, vm.state.value.draft.graph.links.size)
        vm.undo(); assertTrue(vm.state.value.draft.graph.links.isEmpty())
    }

    @Test fun renamingStepDoesNotEraseItsRememberedDuration() {
        val wait = FlowDelayPolicy.rememberLast(60_000).remember(120_000)
        val initial = FlowEditorDraft.empty().addStep("Waschen", wait)
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        vm.openStep(initial.steps.single().id)
        assertEquals(FlowWaitInput("2", FlowWaitUnit.MINUTES, true), vm.state.value.form!!.waitInput)
        vm.field("name", "Buntwäsche"); vm.submitForm()
        val preserved = vm.state.value.draft.waits.values.single()
        assertEquals(wait, preserved)
        assertEquals(60_000L, preserved.defaultDelayMillis)
        assertEquals(120_000L, requireNotNull(preserved.lastUsedDelayMillis))
    }

    @Test fun saveReopensBrokenCapacityBindingAfterTileWasMoved() {
        val initial = FlowEditorDraft.empty().rename("Wäsche")
            .addStep("Waschen", FlowDelayPolicy.fixed(0))
            .addStep("Abhängen", FlowDelayPolicy.fixed(0))
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        val wash = initial.steps[0].id; val unhang = initial.steps[1].id
        vm.place(unhang, wash, FlowTileGraph.Placement.AFTER)
        vm.next(); vm.openResource(null); vm.field("name", "Ständer"); vm.submitForm()
        vm.openLease(); vm.submitForm()
        val leaseId = vm.state.value.draft.capacities.leases.single().key
        assertTrue(vm.prepareSave())
        vm.back(); vm.place(unhang, wash, FlowTileGraph.Placement.RIGHT)
        vm.next()
        assertFalse(vm.prepareSave())
        assertEquals("lease", vm.state.value.form!!.kind)
        assertEquals(leaseId, vm.state.value.form!!.id)
        assertNotNull(vm.state.value.error)
        assertEquals(1, vm.state.value.draft.capacities.leases.size)
    }

    @Test fun saveRejectsCombinedOverbookingAndDuplicateCapacityNames() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Wäsche")
            .addStep("Waschen", FlowDelayPolicy.fixed(0)), SavedStateHandle())
        vm.next(); vm.openResource(null); vm.field("name", "Maschine"); vm.submitForm()
        vm.openLease(); vm.submitForm(); vm.openLease(); vm.submitForm()
        assertFalse(vm.prepareSave()); assertEquals("lease", vm.state.value.form!!.kind)
        vm.closeForm(); vm.openResource(null); vm.field("name", "  MASCHINE  "); vm.submitForm()
        assertFalse(vm.prepareSave()); assertEquals("resource", vm.state.value.form!!.kind)
    }
}
