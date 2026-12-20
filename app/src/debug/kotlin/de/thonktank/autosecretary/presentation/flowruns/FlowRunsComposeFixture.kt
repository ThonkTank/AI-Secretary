package de.thonktank.autosecretary.presentation.flowruns

import de.thonktank.autosecretary.FlowChainFixtures
import de.thonktank.autosecretary.FlowRunsScreenState
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowGraphDefinition
import de.thonktank.autosecretary.domain.model.FlowGraphRun
import de.thonktank.autosecretary.domain.model.FlowGraphRun.State
import de.thonktank.autosecretary.domain.model.FlowGraphRunRecord
import de.thonktank.autosecretary.domain.model.FlowResourceState
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepPrescription
import de.thonktank.autosecretary.domain.model.TaskId
import de.thonktank.autosecretary.domain.model.TaskSlot
import java.time.LocalDate

/** Graph snapshots used by visual and interaction tests. */
object FlowRunsComposeFixture {
    const val NOW = 1_798_714_800_000L
    const val PARALLEL_RUN = "laundry"
    const val FIRST_WAIT = "flow-wait:dry"
    const val SECOND_WAIT = "flow-wait:air"
    const val FIRST_READY_AT = NOW + 7_200_000L
    const val SECOND_READY_AT = NOW + 10_800_000L

    fun runs(): List<FlowRunSummary> = listOf(parallel(), capacity(), collectable())

    fun state(): FlowRunsScreenState = FlowRunsScreenState.idle(NOW).withRuns(runs())

    fun changing(): FlowRunsScreenState = state().withChanging(true)
    fun loading(): FlowRunsScreenState = FlowRunsScreenState.idle(NOW).withLoading(true)
    fun empty(): FlowRunsScreenState = FlowRunsScreenState.idle(NOW)
    fun error(): FlowRunsScreenState = state().withError(1L, "Kapazität für die Wartezeit fehlt.")

    fun parallel(): FlowRunSummary {
        val steps = listOf(
            step("wash", "Wäsche versorgen und nach Farben sortieren", State.DONE),
            step("dry", "Buntwäsche aufhängen", State.WAITING_TIME, FIRST_READY_AT),
            step("air", "Feinwäsche auslüften", State.WAITING_TIME, SECOND_READY_AT),
            step("store", "Trockene Wäsche wegräumen", State.AVAILABLE),
            step("finish", "Schrank schließen", State.BLOCKED),
        )
        val links = listOf(
            FlowTileGraph.Link("wash", "dry"), FlowTileGraph.Link("wash", "air"),
            FlowTileGraph.Link("wash", "store"), FlowTileGraph.Link("dry", "finish"),
            FlowTileGraph.Link("air", "finish"),
        )
        val lease = FlowGraphRun.Lease("dryer-lease", "dryer-window", "rack", "wash", "finish",
            2, false, FlowResourceState.ACTIVE)
        return summary(PARALLEL_RUN, "Wäsche", steps, links, listOf(lease),
            listOf(FlowRunSummary.Resource(lease.resourceId, "Wäscheständer", lease.units, lease.state)))
    }

    private fun capacity(): FlowRunSummary {
        val steps = listOf(
            step("prepare", "Schuhe abwischen", State.DONE),
            step("dry-shoes", "Schuhe trocknen lassen", State.WAITING_RESOURCE),
        )
        val lease = FlowGraphRun.Lease("shoe-lease", "shoe-window", "rack", "dry-shoes", "dry-shoes",
            1, false, FlowResourceState.PLANNED)
        return summary("shoes", "Schuhe pflegen", steps, listOf(FlowTileGraph.Link("prepare", "dry-shoes")),
            listOf(lease), listOf(FlowRunSummary.Resource(lease.resourceId, "Wäscheständer", lease.units, lease.state)))
    }

    private fun collectable(): FlowRunSummary {
        val source = FlowGraphDefinition.Node("template:water", "Blumen gießen",
            StepPrescription.forAmount(StepAmount.none()), "", FlowDelayPolicy.fixed(60_000L))
        val step = FlowGraphRun.Step("water", source, State.DONE, 60_000L, null, NOW - 60_000L, 10L)
        return summary("flowers", "Pflanzen versorgen", listOf(step), emptyList())
    }

    private fun step(id: String, title: String, state: State, readyAt: Long? = null): FlowGraphRun.Step {
        val delay = readyAt?.minus(NOW) ?: 0L
        val source = FlowGraphDefinition.Node("template:$id", title,
            StepPrescription.forAmount(StepAmount.none()), "", FlowDelayPolicy.fixed(delay))
        val acted = state == State.DONE || state == State.WAITING_TIME
        return FlowGraphRun.Step(id, source, state, if (acted) delay else null,
            readyAt, if (acted) NOW else null, if (acted) 10L else 0L)
    }

    private fun summary(
        id: String,
        title: String,
        steps: List<FlowGraphRun.Step>,
        links: List<FlowTileGraph.Link>,
        leases: List<FlowGraphRun.Lease> = emptyList(),
        resources: List<FlowRunSummary.Resource> = emptyList(),
    ): FlowRunSummary {
        val graph = FlowTileGraph(steps.map { it.id }, links)
        val run = FlowGraphRun(id, TaskId.of(id), steps.first().id, graph, steps, leases, 0, false)
        val record = FlowGraphRunRecord(run, id, LocalDate.of(2026, 12, 31), TaskSlot.MORNING, 0, 0, NOW, NOW)
        return FlowChainFixtures.summary(record, title, resources)
    }
}
