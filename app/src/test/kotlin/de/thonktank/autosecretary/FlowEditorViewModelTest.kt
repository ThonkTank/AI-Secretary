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
            vm.openStep(null); vm.changeStepName(name); vm.submitForm()
        }
        val initial = vm.state.value.draft
        val ids = initial.graph.stepIds
        assertEquals(listOf(ids[0]), initial.graph.predecessors(ids[1]))
        assertEquals(listOf(ids[1]), initial.graph.predecessors(ids[2]))
        vm.openStep(null); vm.changeStepName("C"); vm.submitForm()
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
        val form = vm.state.value.form as FlowEditorForm.Step
        assertEquals("", form.nameText)
        assertEquals("1", form.daysText)
        assertEquals(FlowWaitInput("0", FlowWaitUnit.MINUTES, false), form.waitInput)
        vm.changeStepName("Waschen"); vm.changeWaitAmount("2"); vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true); vm.changeStepDays("5"); vm.submitForm()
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
        vm.changeStepName("Start")
        vm.changeWaitAmount("2")
        vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true)
        vm.changeStepDays("0")
        vm.stageStepPosition(FlowStepPosition.Join(target, "B als gemeinsamen Folgeschritt"))
        vm.submitForm()
        assertNotNull(vm.state.value.error)
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.closeForm()
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.openStep(source)
        assertEquals("A", (vm.state.value.form as FlowEditorForm.Step).nameText)
        assertEquals(FlowWaitInput("0", FlowWaitUnit.MINUTES, false), (vm.state.value.form as FlowEditorForm.Step).waitInput)
        vm.changeStepName("Start")
        vm.changeWaitAmount("2")
        vm.changeWaitUnit(FlowWaitUnit.HOURS)
        vm.changeAskOnStart(true)
        vm.changeStepDays("5")
        vm.stageStepPosition(FlowStepPosition.Join(target, "B als gemeinsamen Folgeschritt"))
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.submitForm()
        assertEquals("Start", vm.state.value.draft.step(source).text)
        assertEquals(FlowDelayPolicy.rememberLast(7_200_000L), vm.state.value.draft.waits.getValue(source))
        assertEquals(listOf(source), vm.state.value.draft.graph.predecessors(target))
        assertEquals(5, vm.state.value.draft.step(source).intervalDays)
        vm.openStep(target)
        assertNull((vm.state.value.form as FlowEditorForm.Step).daysText)
        vm.undo()
        assertSame(draft, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun formHistoryAndCapacityDraftSurviveActualParcelRoundTrip() {
        val saved = SavedStateHandle()
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Wäsche"), saved)
        vm.openStep(null); vm.changeStepName("Waschen"); vm.submitForm()
        vm.next(); vm.openResource(null); vm.changeResourceName("Maschine"); vm.submitForm()
        vm.openStep(vm.state.value.draft.steps.single().id); vm.changeStepName("Buntwäsche")
        vm.checkpoint()
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(saved.get<Bundle>("flow_tile_editor"))
            assertTrue(parcel.dataSize() < 4096)
            parcel.setDataPosition(0)
            val copy = parcel.readBundle(javaClass.classLoader)
            val restored = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty(), SavedStateHandle(mapOf("flow_tile_editor" to copy)))
            assertEquals(2, restored.state.value.page)
            assertEquals("Buntwäsche", (restored.state.value.form as FlowEditorForm.Step).nameText)
            assertEquals("Maschine", restored.state.value.draft.capacities.resources.single().name)
            restored.closeForm(); assertEquals("Waschen", restored.state.value.draft.steps.single().text)
            restored.undo(); assertTrue(restored.state.value.draft.capacities.resources.isEmpty())
            assertEquals("Wäsche", restored.state.value.draft.name)
        } finally { parcel.recycle() }
    }

    @Test fun restoredPositionAndInvalidRawWaitSurviveUntilOneConfirmedUndoableEdit() {
        val saved = SavedStateHandle()
        val initial = FlowEditorDraft.empty().rename("Ablauf")
            .addStep("A", FlowDelayPolicy.fixed(0))
            .addStep("B", FlowDelayPolicy.fixed(60_000L))
        val (source, target) = initial.graph.stepIds
        val original = initial.cadence(source, 7)
        val position = FlowStepPosition.Relative(target, FlowTileGraph.Placement.AFTER, false, "Nach B")
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val vm = FlowEditorViewModel(context, original, saved)

        fun assertOriginalDraft(draft: FlowEditorDraft) {
            assertEquals(original.taskId, draft.taskId)
            assertEquals(original.name, draft.name)
            assertEquals(original.nextIdentity, draft.nextIdentity)
            assertEquals(original.steps, draft.steps)
            assertEquals(listOf(source, target), draft.graph.stepIds)
            assertEquals(listOf(source, target), draft.graph.roots())
            assertTrue(draft.graph.links.isEmpty())
            assertEquals(original.waits, draft.waits)
            assertEquals(original.capacities.resources, draft.capacities.resources)
            assertEquals(original.capacities.leases, draft.capacities.leases)
            assertEquals(original.releaseAfterWait, draft.releaseAfterWait)
        }

        vm.openStep(source)
        vm.changeStepName("Start")
        vm.stageStepPosition(position)
        vm.changeWaitAmount("-")
        vm.submitForm()
        val failed = vm.state.value
        val form = failed.form as FlowEditorForm.Step
        assertEquals(position, form.position)
        assertEquals("Start", form.nameText)
        assertEquals(FlowWaitInput("-", FlowWaitUnit.MINUTES, false), form.waitInput)
        assertNull(form.daysText)
        assertNotNull(failed.error)
        assertFalse(failed.canUndo)
        assertFalse(failed.savePending)
        assertOriginalDraft(failed.draft)
        vm.checkpoint()
        assertEquals(failed.error, vm.state.value.error)

        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(saved.get<Bundle>("flow_tile_editor"))
            parcel.setDataPosition(0)
            val copy = parcel.readBundle(javaClass.classLoader)
            val restored = FlowEditorViewModel(context, FlowEditorDraft.empty(), SavedStateHandle(mapOf("flow_tile_editor" to copy)))
            val recovered = restored.state.value
            assertFalse(recovered.restoringSession)
            assertFalse(recovered.loadFailed)
            assertFalse(recovered.savePending)
            assertFalse(recovered.canUndo)
            assertEquals(failed.error, recovered.error)
            assertEquals(form, recovered.form)
            assertOriginalDraft(recovered.draft)

            restored.changeWaitAmount("1,5")
            restored.submitForm()
            val committed = restored.state.value
            assertNull(committed.error)
            assertNull(committed.form)
            assertTrue(committed.canUndo)
            val draft = committed.draft
            assertEquals(setOf(source, target), draft.graph.stepIds.toSet())
            assertEquals(listOf(target), draft.graph.roots())
            assertEquals(listOf(FlowTileGraph.Link(target, source)), draft.graph.links)
            assertEquals(original.step(source).withText("Start"), draft.step(source))
            assertEquals(original.step(target), draft.step(target))
            assertEquals(original.waits + (source to FlowDelayPolicy.fixed(90_000L)), draft.waits)
            assertEquals(original.taskId, draft.taskId)
            assertEquals(original.name, draft.name)
            assertEquals(original.nextIdentity, draft.nextIdentity)
            assertEquals(original.capacities.resources, draft.capacities.resources)
            assertEquals(original.capacities.leases, draft.capacities.leases)
            assertEquals(original.releaseAfterWait, draft.releaseAfterWait)

            restored.undo()
            assertFalse(restored.state.value.canUndo)
            assertOriginalDraft(restored.state.value.draft)
            assertTrue(restored.discardSession())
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
        vm.changeStepName("Geändert")
        vm.changeStepDays("5")
        vm.changeWaitAmount("-1")
        vm.submitForm()
        assertNotNull(vm.state.value.error); assertNotNull(vm.state.value.form)
        assertEquals("-1", (vm.state.value.form as FlowEditorForm.Step).waitInput.amountText)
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
        vm.changeResourceName("Maschine")
        val resource = vm.state.value
        vm.changeWaitAmount("2"); vm.changeWaitUnit(FlowWaitUnit.HOURS); vm.changeAskOnStart(true)
        assertSame(resource, vm.state.value)
        assertTrue(vm.state.value.form is FlowEditorForm.Resource)
        assertEquals("Maschine", (vm.state.value.form as FlowEditorForm.Resource).nameText)
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun capacitiesCanBeAcquiredAndReleasedAtTheSameStepAfterItsWait() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Waschen")
            .addStep("Waschen", FlowDelayPolicy.fixed(7_200_000L)), SavedStateHandle())
        vm.next(); vm.openResource(null); vm.changeResourceName("Maschine"); vm.submitForm()
        vm.openLease(); vm.changeReleaseAfterWait(true); vm.submitForm()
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
        assertEquals(FlowWaitInput("2", FlowWaitUnit.MINUTES, true), (vm.state.value.form as FlowEditorForm.Step).waitInput)
        vm.changeStepName("Buntwäsche"); vm.submitForm()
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
        vm.next(); vm.openResource(null); vm.changeResourceName("Ständer"); vm.submitForm()
        vm.openLease(); vm.submitForm()
        val leaseId = vm.state.value.draft.capacities.leases.single().key
        assertTrue(vm.prepareSave())
        vm.back(); vm.place(unhang, wash, FlowTileGraph.Placement.RIGHT)
        vm.next()
        assertFalse(vm.prepareSave())
        assertTrue(vm.state.value.form is FlowEditorForm.Lease)
        assertEquals(leaseId, vm.state.value.form!!.id)
        assertNotNull(vm.state.value.error)
        assertEquals(1, vm.state.value.draft.capacities.leases.size)
    }

    @Test fun saveRejectsCombinedOverbookingAndDuplicateCapacityNames() {
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), FlowEditorDraft.empty().rename("Wäsche")
            .addStep("Waschen", FlowDelayPolicy.fixed(0)), SavedStateHandle())
        vm.next(); vm.openResource(null); vm.changeResourceName("Maschine"); vm.submitForm()
        vm.openLease(); vm.submitForm(); vm.openLease(); vm.submitForm()
        assertFalse(vm.prepareSave()); assertTrue(vm.state.value.form is FlowEditorForm.Lease)
        vm.closeForm(); vm.openResource(null); vm.changeResourceName("  MASCHINE  "); vm.submitForm()
        assertFalse(vm.prepareSave()); assertTrue(vm.state.value.form is FlowEditorForm.Resource)
    }

    @Test fun resourceAndLeaseChangesKeepRawInputAndCommitOnlyTheConfirmedForm() {
        val steps = FlowEditorDraft.empty().rename("Wäsche")
            .appendStep("Vorbereiten", FlowDelayPolicy.fixed(0))
            .appendStep("Waschen", FlowDelayPolicy.fixed(0))
            .appendStep("Trocknen", FlowDelayPolicy.fixed(0))
        val (first, middle, last) = steps.graph.stepIds
        val resources = steps.capacities.addResource("Maschine", 4).addResource("Ständer", 5)
        val firstResource = resources.resources[0].key
        val secondResource = resources.resources[1].key
        val capacities = resources.addLease(firstResource, first, last, 1)
        val initial = steps.withCapacities(capacities)
        val leaseId = capacities.leases.single().key
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())

        vm.openResource(firstResource)
        vm.changeResourceName("  Neue Maschine  ")
        vm.changeResourceTotal("")
        val resource = vm.state.value
        vm.changeStepName("Falsches Formular")
        vm.changeLeaseQuantity("2")
        vm.changeReleaseAfterWait(true)
        assertSame(resource, vm.state.value)
        vm.submitForm()
        assertNotNull(vm.state.value.error)
        assertEquals("", (vm.state.value.form as FlowEditorForm.Resource).totalText)
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.closeForm()
        vm.openResource(firstResource)
        assertEquals("Maschine", (vm.state.value.form as FlowEditorForm.Resource).nameText)
        vm.changeResourceTotal("3")
        vm.submitForm()
        assertEquals(3, vm.state.value.draft.capacities.resource(firstResource).capacity)
        vm.undo()
        assertSame(initial, vm.state.value.draft)

        vm.openLease(leaseId)
        vm.changeLeaseResource(secondResource)
        vm.changeLeaseQuantity("0,")
        vm.changeLeaseFrom(middle)
        vm.changeLeaseTo(last)
        vm.changeReleaseAfterWait(true)
        val lease = vm.state.value
        vm.changeResourceName("Falsches Formular")
        vm.changeStepDays("5")
        assertSame(lease, vm.state.value)
        vm.submitForm()
        assertNotNull(vm.state.value.error)
        assertEquals("0,", (vm.state.value.form as FlowEditorForm.Lease).quantityText)
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
        vm.changeLeaseQuantity("2")
        vm.submitForm()
        val committed = vm.state.value.draft.capacities.leases.single()
        assertEquals(leaseId, committed.key)
        assertEquals(secondResource, committed.resourceKey)
        assertEquals(2, committed.units)
        assertEquals(middle, committed.acquireStepId)
        assertEquals(last, committed.releaseStepId)
        assertEquals(true, vm.state.value.draft.releaseAfterWait[leaseId])
        vm.undo()
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun stagedPositionControlsCadenceWithoutChangingTheDraftBeforeConfirmation() {
        val steps = FlowEditorDraft.empty().addStep("A", FlowDelayPolicy.fixed(0))
            .addStep("B", FlowDelayPolicy.fixed(0))
        val (source, target) = steps.graph.stepIds
        val initial = steps.cadence(source, 7)
        val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), initial, SavedStateHandle())
        vm.openStep(source)
        vm.changeStepName("Start")
        vm.changeStepDays("5")
        vm.stageStepPosition(FlowStepPosition.Relative(target, FlowTileGraph.Placement.AFTER, false, "Nach B"))
        assertNull((vm.state.value.form as FlowEditorForm.Step).daysText)
        vm.changeStepDays("9")
        assertNull((vm.state.value.form as FlowEditorForm.Step).daysText)
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)

        vm.stageStepPosition(FlowStepPosition.Relative(target, FlowTileGraph.Placement.RIGHT, false, "Rechts neben B"))
        assertEquals("7", (vm.state.value.form as FlowEditorForm.Step).daysText)
        assertEquals("Start", (vm.state.value.form as FlowEditorForm.Step).nameText)
        vm.submitForm()
        assertEquals("Start", vm.state.value.draft.step(source).text)
        assertEquals(7, vm.state.value.draft.step(source).intervalDays)
        assertTrue(source in vm.state.value.draft.graph.roots())
        vm.undo()
        assertSame(initial, vm.state.value.draft)
        assertFalse(vm.state.value.canUndo)
    }
}
