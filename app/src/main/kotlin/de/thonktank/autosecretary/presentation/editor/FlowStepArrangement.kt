package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.FlowEditorDraft
import de.thonktank.autosecretary.FlowEditorForm
import de.thonktank.autosecretary.FlowEditorViewModel
import de.thonktank.autosecretary.FlowStepPosition
import de.thonktank.autosecretary.domain.model.FlowTileGraph.Placement

/** The dialog offers the same legal placements as dragging and commits them with the other fields. */
@Composable
internal fun FlowStepArrangement(form: FlowEditorForm.Step, draft: FlowEditorDraft, palette: DayPalette,
                                 editor: FlowEditorViewModel, close: () -> Unit) {
    val source = requireNotNull(form.id)
    val graph = draft.graph
    var mode by rememberSaveable(source) { mutableStateOf<FlowTileMove?>(null) }
    var target by rememberSaveable(source) { mutableStateOf<String?>(null) }
    EditorText(draft.step(source).text, Color.argb(palette.ink2), 17, serif = false)
    val frontier = remember(graph, source) { tileFrontier(graph, source) }
    val modes = buildList {
        add(FlowTileMove.STEP to "Schritt verschieben")
        if (graph.branchFrom(source).size > 1) add(FlowTileMove.BRANCH to "Zweig verschieben")
        add(FlowTileMove.JOIN to "Zusammenführen")
        if (frontier.size > 1) add(FlowTileMove.RESIZE_RIGHT to "Vorgänger wählen")
    }
    val kind = mode
    if (kind == null) {
        modes.forEach { (value, label) ->
            EditorButton(label, palette, { mode = value }, modifier = Modifier.fillMaxWidth()
                .testTag("flow-editor:handle:${value.name}"))
        }
    } else if (kind == FlowTileMove.RESIZE_RIGHT) {
        for (first in frontier.indices) for (last in first..frontier.lastIndex) {
            val parents = frontier.subList(first, last + 1)
            if (tileWidthProposal(graph, source, parents) == null) continue
            val label = "Nach " + parents.joinToString(" und ") { draft.step(it).text }
            EditorButton(label, palette, {
                editor.stageStepPosition(FlowStepPosition.After(parents, label))
                close()
            }, modifier = Modifier.fillMaxWidth().testTag("flow-editor:width:${parents.joinToString(",")}"))
        }
    } else {
        graph.stepIds.filter { it != source }.forEach { id ->
            val choices = remember(graph, source, id, kind) {
                if (kind == FlowTileMove.JOIN) listOfNotNull(tileProposal(graph, source, id, kind))
                else listOf(Placement.BEFORE, Placement.AFTER, Placement.LEFT, Placement.RIGHT)
                    .mapNotNull { tileProposal(graph, source, id, kind, it) }
            }
            if (choices.isEmpty()) return@forEach
            val name = draft.step(id).text
            EditorButton(name, palette, { target = id }, modifier = Modifier.fillMaxWidth()
                .testTag("flow-editor:target:$id"))
            if (target == id) choices.forEach { option ->
                val label = when (option.placement) {
                    Placement.BEFORE -> "Vor $name"
                    Placement.AFTER -> "Nach $name"
                    Placement.LEFT -> "Links neben $name"
                    Placement.RIGHT -> "Rechts neben $name"
                    else -> "$name als gemeinsamen Folgeschritt"
                }
                val placementTag = option.placement?.name ?: "JOIN"
                EditorButton(label, palette, {
                    val position = option.placement?.let {
                        FlowStepPosition.Relative(id, it, kind == FlowTileMove.BRANCH, label)
                    } ?: FlowStepPosition.Join(id, label)
                    editor.stageStepPosition(position)
                    close()
                }, modifier = Modifier.fillMaxWidth().testTag("flow-editor:placement:$id:$placementTag"))
            }
        }
    }
    EditorButton("Zurück zum Schritt", palette, close, modifier = Modifier.fillMaxWidth())
}
