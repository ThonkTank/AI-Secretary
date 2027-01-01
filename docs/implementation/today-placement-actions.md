# Today placement actions

## Behavior

The Today overview lists the visible tasks. Activating a title opens its detail view. The
ViewModel saves the selected item kind and ID across activity recreation. Returning to the
overview clears this selection. Opening a task or flow sheet preserves the queue and rewards.

Hide removes a row for the current local day. Undo or the hidden group restores the row.
These actions persist independently of placement, task completion and flow execution.

Later moves an item after the last visible item in its presentation section. If already last,
it moves after the next section's items (including empty sections): MORNING, MIDDAY, EVENING,
LATER. From the end of LATER it is hidden until the next local calendar day, then returns at the
end of its original section. Even a single remaining item can be deferred. A manually placed
focus shows its current section, so advancing through empty sections has visible feedback.

## Ownership and persistence

`TodayViewModel.dispatch` serializes Today actions. The ViewModel routes placement, flow,
reward and timer actions directly. `TodayCoordinator` owns step selection and the in-card
reorder preview. Dropping a step emits one `ReorderWrite` whose ID correlates success or
failure with that drag. Open normal steps can be reordered directly by long-press drag
or the existing accessibility move actions; there is no separate sort mode or dialog.
The order still belongs to the selected execution, not the reusable template.
`MoveTodayStep` reads the full execution order in one transaction. A step deferred until
tomorrow stays in that order. Moving B before A in [A, deferred X, B] persists [B, A, X].
Only a non-null target absent from the full order needs a second owner lookup to distinguish
a missing step from a step in another execution.
The footer's + Schritt button opens a complete creation draft in the shared Compose step
editor. `TodayStepDialogs` owns its fixed execution target, fields, errors and request ID.
`AddTodayStep.executeOnce` appends the template, selected execution snapshot and durable
`TODAY_STEP_ADD` receipt atomically. Each order gets its own append position. Cadence applies
to future executions; the explicit addition appears in the selected execution immediately.
Opening, cancellation and draft restoration create no rows. Restored creation drafts reconcile
their receipt before accepting edits, and repeated committed requests never recreate a step.
The common field editor and validator also serve editing and the task wizard. There is no
separate native title dialog or immediate UI submit write path.
RemoveTodayStep deletes the selected untouched execution and its reusable template in the
same transaction after confirmation; a fresh check rejects completed steps, recorded results,
timers and non-normal tasks. Other materialized executions, reward bookings and history are
not changed. The remaining template positions and the selected execution positions are compacted
independently in their existing relative order within the same transaction. Only changed positions
are written; ambiguous position sequences are not guessed. A repeated removal of the same identity
returns UNAVAILABLE without another write.
Schema 38 repairs unambiguous sparse normal template groups and open normal execution groups once,
leaving closed history and flow-bound groups unchanged. An otherwise permitted undo of a normal
completion compacts the reopened execution in its own order in the existing undo transaction.

The `today_placements` table is keyed by item kind and ID. It stores the visibility date,
presentation section and queue position. `Integer.MAX_VALUE` represents returning at the
end of a section.

`TodayQueue` orders regular tasks and flow sheets for the app, widget and movement commands.
The baseline order uses date, section, order and identity. Movement commands read those
fields and identify the open steps on held occurrences. Flow sheets share the dashboard's
capacity, offer and waiting rules.

`MoveTodayItem` reads and writes in one transaction. Visible cards are the input anchors for moves, not a separate index space. Each move
updates the same ordered set that is reconstructed before filtering hidden or held cards.
The first move records positions in that set, including hidden and held cards. Later moves
write newly arrived cards and those whose stored visibility date, section or position changed.
A visible no-op does not reindex the queue; Hide and Restore only change visibility. Unplaced cards follow baseline order and saved positions
anchor existing cards within it. A future placement hides its card until the visibility date.
Missing and stale targets leave the queue untouched. A failed write rolls back the move.

The Room adapter filters orphaned and completed placements on reads. Day planning removes
them from storage. A flow with active candidates or an uncollected run retains its placement
while waiting. The sheet becomes actionable again when a step or collection is available.

## Verification

- `TodayPlacementRoomTest` covers overdue work, empty sections, tomorrow visibility, the first
  placement, app/widget agreement, reopening, stale targets, completion cleanup and rollback
  on Robolectric API 26 and 35. Its API 35 growth cases compare full-dashboard and movement
  reads at 20 and 1,200 initial cards and count writes for an adjacent swap after new work arrives.
- `StepFlowRuntimeRobolectricTest` covers mixed normal/flow ordering with unchanged candidates
  and resources. `GraphFlowRuntimePersistenceTest` covers waiting runs, available follow-up steps
  and Tau collection during queue operations.
- `TodayActionIntegrationRobolectricTest` covers title selection, queue order, hide/restore,
  detail actions and Room state after reopening.
- `TodayInteractionInstrumentationTest` exercises overview and detail navigation, step
  editing, sorting and restoring a hidden task through the product activity.
