package de.thonktank.autosecretary

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.domain.repository.ComboPolicySource
import java.time.LocalDate
import java.time.LocalTime
import de.thonktank.autosecretary.domain.model.FlowGraphBaseline
import de.thonktank.autosecretary.domain.model.CapacityResource
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class FlowEditorSessionStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val id = UUID.randomUUID().toString()
    private fun store() = FlowEditorSessionStore(temporary.root, id)
    private fun directory() = File(temporary.root, id)

    @Test fun baselineSurvivesRenamingUndoFrozenSaveAndSessionRecovery() {
        val boundary = FlowGraphBaseline("Original title and definition 🪴", listOf(CapacityResource("sink", "Spüle", 2)))
        val original = FlowEditorDraft.empty().rename("Original").appendStep("Waschen", FlowDelayPolicy.fixed(0))
            .withBaseline(boundary)
        val before = FlowSessionRevision.fresh(original)
        val current = FlowSessionRevision.fresh(original.appendStep("Trocknen", FlowDelayPolicy.fixed(0)).rename("Neu"))
        val frozen = current.copy(draft = current.draft.rename("Eingefroren"))
        val writer = store()
        writer.schedule(FlowSessionSnapshot(current, listOf(before), pendingKey = "request", pending = frozen))
        writer.close()

        val owner = store()
        val recovered = owner.restore()
        assertEquals(boundary, recovered.current.draft.baseline)
        assertSame(recovered.current.draft.baseline, recovered.history.single().draft.baseline)
        assertSame(recovered.current.draft.baseline, recovered.pending!!.draft.baseline)
        assertEquals("Neu", recovered.current.draft.name)
        assertEquals("Original", recovered.history.single().draft.name)
        assertEquals("Eingefroren", recovered.pending!!.draft.name)
        assertEquals(boundary, recovered.current.draft.edit().baseline)
        assertEquals(boundary, FlowEditorDraft.fromBundle(current.draft.toBundle()).baseline)
        owner.discard()
    }

    @Test fun mixedBaselinesCannotReplaceThePreviouslyReadableSession() {
        val firstBoundary = FlowGraphBaseline("loaded first", emptyList())
        val secondBoundary = FlowGraphBaseline("loaded second", emptyList())
        val first = FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Gesicherter Entwurf")
            .appendStep("Waschen", FlowDelayPolicy.fixed(0)).withBaseline(firstBoundary))
        val foreign = FlowSessionRevision.fresh(first.draft.rename("Fremder Ausgangsstand").withBaseline(secondBoundary))
        val invalidStates = listOf(
            FlowSessionSnapshot(first, history = listOf(foreign)),
            FlowSessionSnapshot(first, pendingKey = "request", pending = foreign),
        )
        for (invalid in invalidStates) {
            val writer = store()
            writer.schedule(FlowSessionSnapshot(first)); writer.checkpoint()
            val previousHead = File(directory(), "head").readBytes()
            writer.schedule(invalid)
            assertThrows(IOException::class.java) { writer.checkpoint() }
            assertArrayEquals(previousHead, File(directory(), "head").readBytes())
            assertThrows(IOException::class.java) { writer.close() }
            val owner = store()
            val recovered = owner.restore()
            assertEquals("Gesicherter Entwurf", recovered.current.draft.name)
            assertEquals(firstBoundary, recovered.current.draft.baseline)
            assertTrue(recovered.history.isEmpty())
            assertNull(recovered.pending)
            owner.discard()
        }
    }

    @Test @Config(sdk = [35]) fun oneLoadedBaselineHasConstantStorageCostAcrossOneHundredUndoRevisions() {
        val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            var nextId = 0
            val clock = object : Clock {
                override fun today() = LocalDate.of(2026, 9, 11)
                override fun time() = LocalTime.NOON
            }
            val app = ApplicationUseCaseComposition(database, clock, { "metric-id-${++nextId}" }, ComboPolicySource.defaults())
            var seed = FlowEditorDraft.empty().rename("Hundert Schritte")
            repeat(100) { seed = seed.appendStep("Schritt $it", FlowDelayPolicy.fixed(0)) }
            val id = app.flows.saveGraph.execute(seed.edit())
            val loaded = FlowEditorDraft.from(app.flows.loadGraph.execute(id))
            val boundary = requireNotNull(loaded.baseline)
            val revisions = (0..100).map { index ->
                FlowSessionRevision.fresh(loaded.editStep(loaded.steps.first().id, "Änderung $index", FlowDelayPolicy.fixed(0)))
            }
            val checked = FlowSessionSnapshot(revisions.last(), revisions.dropLast(1))
            val unknown = checked.copy(current = checked.current.copy(draft = checked.current.draft.withBaseline(null)),
                history = checked.history.map { it.copy(draft = it.draft.withBaseline(null)) })
            val beforeHead = FlowSessionCodec.encodeHead(1, unknown).size
            val afterHead = FlowSessionCodec.encodeHead(1, checked).size
            val plain = FlowSessionSnapshot(unknown.current)
            val protected = FlowSessionSnapshot(checked.current)
            assertEquals(afterHead - beforeHead,
                FlowSessionCodec.encodeHead(1, protected).size - FlowSessionCodec.encodeHead(1, plain).size)
            val structuralBytes = revisions.sumOf { revision ->
                val bytes = FlowSessionCodec.encodeDraft(revision.draft)
                assertArrayEquals(bytes, FlowSessionCodec.encodeDraft(revision.draft.withBaseline(null)))
                bytes.size
            }
            val writer = store()
            writer.schedule(checked); writer.close()
            val owner = store()
            val restored = owner.restore()
            assertEquals(boundary, restored.current.draft.baseline)
            assertTrue(restored.history.all { it.draft.baseline === restored.current.draft.baseline })
            assertEquals(structuralBytes.toLong(), directory().listFiles()!!.filter { it.extension == "draft" }.sumOf { it.length() })
            println("FLOW_BASELINE_STORAGE steps=100 undo=100 beforeHead=$beforeHead afterHead=$afterHead " +
                "revisionBytes=$structuralBytes beforeTotal=${beforeHead + structuralBytes} afterTotal=${afterHead + structuralBytes}")
            owner.discard()
        } finally { database.close() }
    }

    @Test fun inputChangesReuseStructureAndRecoverRawTextHistoryAndFrozenSave() {
        val store = store()
        val before = FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Anfang"))
        val wait = FlowDelayPolicy.rememberLast(86_400_000L).remember(2_400_000_000L)
        val step = before.draft.appendStep("Änderung", wait)
        val stepId = step.steps.single().id
        val resources = step.capacities.addResource("Spüle", 2)
        val capacities = resources.addLease(resources.resources.single().key, stepId, stepId, 2)
        val leaseId = capacities.leases.single().key
        val structure = step.withCapacities(capacities).releaseAfter(leaseId, true)
        val current = FlowSessionRevision.fresh(structure)
        store.schedule(FlowSessionSnapshot(current, history = listOf(before)))
        store.checkpoint()
        val revision = File(directory(), "${current.id}.draft")
        assertTrue(revision.setLastModified(1_600_000_000_000L))
        val text = " roh 🪴, ".repeat(9000) + '\uD83D'
        val waitInput = FlowWaitInput(text, FlowWaitUnit.DAYS, true)
        val renamed = current.copy(draft = structure.rename("  Titel 🪴  "))
        store.schedule(FlowSessionSnapshot(renamed, listOf(before), page = 2,
            form = FlowEditorForm.Step(stepId, "Entwurf 🪴", waitInput, "1"),
            error = "Eingabe prüfen", loadId = "existing"))
        store.close()

        val reopened = store()
        val recovered = reopened.restore()
        assertEquals(1_600_000_000_000L, revision.lastModified())
        assertEquals(2, directory().listFiles()!!.count { it.extension == "draft" })
        assertEquals("  Titel 🪴  ", recovered.current.draft.name)
        val form = recovered.form as FlowEditorForm.Step
        assertEquals(waitInput, form.waitInput)
        assertEquals("Entwurf 🪴", form.nameText)
        assertEquals("Anfang", recovered.history.single().draft.name)
        assertEquals(2, recovered.page)
        assertEquals("existing", recovered.loadId)
        assertEquals("Eingabe prüfen", recovered.error)
        assertEquals(wait, recovered.current.draft.waits.getValue(stepId))
        assertEquals(true, recovered.current.draft.releaseAfterWait[leaseId])
        assertEquals(2, recovered.current.draft.capacities.leases.single().units)
        assertEquals(resources.resources.single().key, recovered.current.draft.capacities.resources.single().key)
        assertEquals(structure.nextIdentity, recovered.current.draft.nextIdentity)
        reopened.schedule(recovered.copy(pendingKey = "request", pending = recovered.current, form = null))
        reopened.checkpoint()
        val owner = store()
        val replay = owner.restore()
        assertEquals("request", replay.pendingKey)
        assertEquals(replay.current.id, replay.pending!!.id)
        assertEquals("  Titel 🪴  ", replay.pending.draft.name)
        owner.discard()
        assertFalse(directory().exists())
    }

    @Test fun versionOneStepFormPreservesRawInputUndoAndFrozenSave() {
        val recovered = restoreVersionOneHead("step-raw")
        val form = recovered.form as FlowEditorForm.Step
        assertEquals("draft:1", form.id)
        assertEquals(FlowWaitInput("0,", FlowWaitUnit.HOURS, false), form.waitInput)
        assertEquals("Geändert 🪴", form.nameText)
        assertEquals("5", form.daysText)
        assertEquals("  Titel 🪴  ", recovered.current.draft.name)
        assertEquals("Anfang", recovered.history.single().draft.name)
        assertEquals("legacy-request", recovered.pendingKey)
        assertEquals(recovered.current.id, recovered.pending!!.id)
        assertEquals("Eingefroren", recovered.pending!!.draft.name)
        assertEquals("Eingabe prüfen", recovered.error)
        assertNull(recovered.current.draft.baseline)
        assertNull(recovered.pending!!.draft.baseline)
        assertTrue(recovered.history.all { it.draft.baseline == null })
    }

    @Test fun versionOnePartialStepKeepsRawUtf16AndFillsOnlyMissingFields() {
        val form = restoreVersionOneHead("step-partial").form as FlowEditorForm.Step
        assertEquals(FlowWaitInput(" roh 🪴, ".repeat(9000) + '\uD83D', FlowWaitUnit.HOURS, true), form.waitInput)
        assertEquals("Waschen", form.nameText)
        assertEquals("1", form.daysText)
    }

    @Test fun versionOneCadenceBecomesAStepWithItsOwnRawDaysAndRememberedWait() {
        val form = restoreVersionOneHead("cadence-defaults").form as FlowEditorForm.Step
        assertEquals(FlowWaitInput("2", FlowWaitUnit.HOURS, true), form.waitInput)
        assertEquals("Waschen", form.nameText)
        assertEquals("5", form.daysText)
    }

    @Test fun versionOnePositionedStepDoesNotRegainRemovedCadenceFields() {
        val form = restoreVersionOneHead("step-positioned").form as FlowEditorForm.Step
        assertEquals(FlowWaitInput("1,5", FlowWaitUnit.MINUTES, true), form.waitInput)
        assertEquals("Geändert", form.nameText)
        assertNull(form.daysText)
        assertEquals(FlowStepPosition.Relative("draft:2", FlowTileGraph.Placement.AFTER,
            false, "Nach Trocknen"), form.position)
    }

    @Test fun versionOneNewStepDefaultsToZeroMinutesWithoutAsking() {
        val form = restoreVersionOneHead("new-step-defaults").form as FlowEditorForm.Step
        assertNull(form.id)
        assertEquals(FlowWaitInput("0", FlowWaitUnit.MINUTES, false), form.waitInput)
        assertEquals("Neu", form.nameText)
        assertNull(form.daysText)
    }

    @Test fun versionOneUnknownUnitIsRejectedInsteadOfChangingTheInput() {
        assertThrows(IOException::class.java) { restoreVersionOneHead("step-unknown-unit") }
    }

    @Test fun versionOneExplicitEmptyInputIsNotReplacedByDraftDefaults() {
        val form = restoreVersionOneHead("step-empty").form as FlowEditorForm.Step
        assertEquals("", form.nameText)
        assertEquals("", form.daysText)
        assertEquals(FlowWaitInput("", FlowWaitUnit.HOURS, false), form.waitInput)
    }

    @Test fun versionOneResourceAndLeaseKeepUnsubmittedRawValuesWhenCheckpointedAgain() {
        val steps = legacyDraft()
        val resources = steps.capacities.addResource("Maschine", 3)
        val capacities = resources.addLease(resources.resources.single().key, "draft:1", "draft:2", 2)
        val draft = steps.withCapacities(capacities)
        val cases = listOf(
            "resource-raw" to FlowEditorForm.Resource("flow-resource:1", "  Maschine 🪴  ", "0,"),
            "lease-raw" to FlowEditorForm.Lease("flow-lease:1", "flow-resource:1", "",
                "draft:1", "draft:2", true),
        )
        for ((fixture, expected) in cases) {
            val recovered = restoreVersionOneHead(fixture, draft)
            assertEquals(expected, recovered.form)
            val writer = store()
            writer.restore()
            writer.schedule(recovered)
            writer.close()
            assertEquals(expected, store().restore().form)
        }
    }

    @Test fun versionOneJoinAndWidthKeepTheStagedActionAndOldParentMembershipRules() {
        val join = restoreVersionOneHead("step-join").form as FlowEditorForm.Step
        assertEquals(FlowStepPosition.Join("draft:2", "Trocknen als gemeinsamen Folgeschritt"), join.position)
        assertEquals("5", join.daysText)
        val draft = independentSteps()
        val width = restoreVersionOneHead("step-width", draft).form as FlowEditorForm.Step
        // The v1 map stores draft:2 first and draft:1 with "false". Membership, not its value,
        // selected parents; positionedGraph used graph order. Keep that existing interpretation.
        assertEquals(FlowStepPosition.After(listOf("draft:1", "draft:2"),
            "Nach Waschen und Trocknen"), width.position)
        assertNull(width.daysText)
    }

    @Test fun unknownStoredFormOrPlacementCannotBecomeAnEditableFallback() {
        for (fixture in listOf("unknown-form", "step-unknown-position")) {
            assertThrows(IOException::class.java) { restoreVersionOneHead(fixture) }
        }
    }

    @Test fun stagedParentSelectionAndHistoryAreFrozenBeforeTheWriteRuns() {
        val writer = store()
        val draft = independentSteps()
        val parents = mutableListOf("draft:1", "draft:2")
        val history = mutableListOf(FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Anfang")))
        val form = FlowEditorForm.Step.open(draft, "draft:3").copy(daysText = null,
            position = FlowStepPosition.After(parents, "Nach beiden Starts"))
        writer.schedule(FlowSessionSnapshot(FlowSessionRevision.fresh(draft), history, form = form))
        parents.clear()
        parents.add("changed after enqueue")
        history.clear()
        writer.close()
        val recovered = store().restore()
        assertEquals("Anfang", recovered.history.single().draft.name)
        assertEquals(form, recovered.form)
        assertEquals(listOf("draft:1", "draft:2"),
            ((recovered.form as FlowEditorForm.Step).position as FlowStepPosition.After).parents)
    }

    @Test fun typedFormsAndAllRelativePlacementsRoundTripWithoutParsingPartialText() {
        val writer = store()
        val steps = independentSteps()
        val draft = steps.withCapacities(steps.capacities.addResource("Maschine", 2))
        val revision = FlowSessionRevision.fresh(draft)
        val forms = listOf<FlowEditorForm>(
            FlowEditorForm.Resource(null, "", "-"),
            FlowEditorForm.Lease(null, "flow-resource:1", "0,", "draft:1", "draft:2", false),
        ) + FlowTileGraph.Placement.values().map { placement ->
            FlowEditorForm.Step("draft:3", "", FlowWaitInput("0,", FlowWaitUnit.DAYS, true), "",
                FlowStepPosition.Relative("draft:1", placement, true, "Vorgemerkt"))
        }
        for (form in forms) {
            writer.schedule(FlowSessionSnapshot(revision, form = form))
            writer.checkpoint()
            assertEquals(form, writer.restore().form)
        }
        writer.discard()
    }

    /**
     * The six original heads follow the v1 layout at 9f5dfae3 and remain byte-identical.
     * Additional resource/lease, empty-input, JOIN/WIDTH and invalid-discriminator heads use the
     * same unchanged layout at 1c566d943. All heads were generated independently
     * with Python big-endian primitives/UTF-16/CRC32, not by either version of this Kotlin codec.
     * Only the unchanged structural draft files are written here; the form bytes stay frozen.
     */
    private fun restoreVersionOneHead(name: String, current: FlowEditorDraft = legacyDraft()): FlowSessionSnapshot {
        val currentId = "11111111-1111-4111-8111-111111111111"
        val previousId = "22222222-2222-4222-8222-222222222222"
        assertTrue(directory().mkdirs() || directory().isDirectory)
        File(directory(), "$currentId.draft").writeBytes(FlowSessionCodec.encodeDraft(current))
        File(directory(), "$previousId.draft").writeBytes(FlowSessionCodec.encodeDraft(FlowEditorDraft.empty()))
        requireNotNull(javaClass.getResourceAsStream("/flow-session-v1/$name.head")).use {
            File(directory(), "head").writeBytes(it.readBytes())
        }
        return store().restore()
    }

    private fun legacyDraft() = FlowEditorDraft.empty()
        .appendStep("Waschen", FlowDelayPolicy.rememberLast(86_400_000L).remember(7_200_000L))
        .appendStep("Trocknen", FlowDelayPolicy.fixed(0))

    private fun independentSteps() = FlowEditorDraft.empty()
        .addStep("Waschen", FlowDelayPolicy.fixed(0))
        .addStep("Trocknen", FlowDelayPolicy.fixed(0))
        .addStep("Einräumen", FlowDelayPolicy.fixed(0))

    @Test fun failedWritePreservesPreviousHeadAndCanBeRetried() {
        val store = store()
        val initial = FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Old"))
        store.schedule(FlowSessionSnapshot(initial)); store.checkpoint()
        val head = File(directory(), "head")
        val original = head.readBytes()
        val next = FlowSessionRevision.fresh(initial.draft.appendStep("Next", FlowDelayPolicy.fixed(0)))
        // Prevent the atomic rename of the new revision while the old head is still usable.
        val blocker = File(directory(), "${next.id}.draft")
        assertTrue(blocker.mkdir())
        store.schedule(FlowSessionSnapshot(next, listOf(initial)))
        assertThrows(IOException::class.java) { store.checkpoint() }
        assertArrayEquals(original, head.readBytes())
        assertTrue(blocker.delete())
        store.schedule(FlowSessionSnapshot(next, listOf(initial))); store.checkpoint()
        val owner = store()
        assertEquals(next.id, owner.restore().current.id)
        owner.discard()
    }

    @Test fun droppingUndoStepsReclaimsOnlyUnreferencedRevisions() {
        val store = store()
        val revisions = (0..101).map { FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("$it")) }
        store.schedule(FlowSessionSnapshot(revisions[100], revisions.take(100))); store.checkpoint()
        store.schedule(FlowSessionSnapshot(revisions[101], revisions.subList(1, 101))); store.checkpoint()
        assertEquals(101, directory().listFiles()!!.count { it.extension == "draft" })
        val owner = store()
        val restored = owner.restore()
        assertEquals((1..100).map(Int::toString), restored.history.map { it.draft.name })
        assertEquals("101", restored.current.draft.name)
        owner.discard()
    }

    @Test fun missingAndDamagedDataCannotRestoreAsAnEmptyDraft() {
        val store = store()
        assertThrows(IOException::class.java) { store.restore() }
        val draft = FlowSessionRevision.fresh(FlowEditorDraft.empty())
        store.schedule(FlowSessionSnapshot(draft)); store.checkpoint()
        val file = File(directory(), "${draft.id}.draft")
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertThrows(IOException::class.java) { store().restore() }
        store.discard()
    }

    @Test fun failedRestoreCannotDiscardASubsequentlyRepairedSession() {
        val writer = store()
        val broken = FlowSessionRevision.fresh(FlowEditorDraft.empty())
        writer.schedule(FlowSessionSnapshot(broken)); writer.checkpoint()
        assertTrue(File(directory(), "${broken.id}.draft").delete())
        val reader = store()
        assertThrows(IOException::class.java) { reader.restore() }
        val fixed = FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Gerettet"))
        writer.schedule(FlowSessionSnapshot(fixed)); writer.checkpoint()
        assertThrows(IOException::class.java) { reader.discard() }
        assertEquals("Gerettet", store().restore().current.draft.name)

        File(directory(), "head").writeText("defekt")
        val damaged = store()
        assertThrows(IOException::class.java) { damaged.restore() }
        damaged.discard()
        assertFalse(directory().exists())
    }

    @Test fun failedOwnershipTransferLeavesTheLastReadableCheckpointIntact() {
        val snapshot = FlowSessionSnapshot(FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Entwurf")))
        val previous = store()
        previous.schedule(snapshot)
        previous.close()
        val head = File(directory(), "head")
        val last = FlowSessionCodec.encodeHead(Long.MAX_VALUE, snapshot)
        head.writeBytes(last)

        assertThrows(IOException::class.java) { store().restore() }
        assertArrayEquals(last, head.readBytes())
    }

    @Test fun restoreRejectsLateWritesBeforeTheFirstNewEdit() {
        val previous = store()
        val snapshot = FlowSessionSnapshot(FlowSessionRevision.fresh(FlowEditorDraft.empty().rename("Entwurf")))
        previous.schedule(snapshot)
        previous.checkpoint()
        val current = store()
        val recovered = current.restore()

        previous.schedule(snapshot.copy(error = "veraltet"))
        assertThrows(IOException::class.java) { previous.checkpoint() }
        assertThrows(IOException::class.java) { previous.discard() }
        current.schedule(recovered.copy(page = 2))
        current.close()
        val next = store().restore()
        assertEquals(2, next.page)
        assertNull(next.error)
        assertEquals("Entwurf", next.current.draft.name)
    }

    @Test fun aStaleWriterCannotOverwriteOrDiscardANewerCheckpoint() {
        val first = store()
        val draft = FlowSessionRevision.fresh(FlowEditorDraft.empty())
        first.schedule(FlowSessionSnapshot(draft)); first.checkpoint()
        val second = store()
        second.schedule(second.restore().copy(error = "newer")); second.checkpoint()
        first.schedule(FlowSessionSnapshot(draft, error = "stale"))
        assertThrows(IOException::class.java) { first.checkpoint() }
        assertThrows(IOException::class.java) { first.discard() }
        val owner = store()
        assertEquals("newer", owner.restore().error)
        owner.discard()
    }
}
