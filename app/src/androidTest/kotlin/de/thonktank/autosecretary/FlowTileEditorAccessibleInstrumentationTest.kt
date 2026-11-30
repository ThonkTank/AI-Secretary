package de.thonktank.autosecretary

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Semantic scrolling must not accidentally grab a tile; pointer tests use a separate real-time host. */
// Espresso's idle bridge itself (not just touch injection) uses an API removed in 37.
// The native accessibility journey in FlowTileEditorInstrumentationTest covers every API.
@SdkSuppress(maxSdkVersion = 36)
class FlowTileEditorAccessibleInstrumentationTest {
    @get:Rule val compose = createAndroidComposeRule<FlowTileEditorHarnessActivity>()

    @Test fun explicitJoinIsAvailableWithoutDraggingAndIsNotAppliedBeforeConfirmation() {
        val ids = compose.activity.editor.state.value.draft.graph.stepIds
        compose.onNodeWithTag("flow-editor:tile:${ids[2]}")
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        // Use the accessibility actions themselves, not Compose's API-37-incompatible
        // touch input dispatcher. Real touch/mouse remain covered by the native host.
        compose.onNodeWithTag("flow-editor:arrange").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("flow-editor:handle:JOIN").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("flow-editor:target:${ids[1]}").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("flow-editor:placement:${ids[1]}:JOIN").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle { assertEquals(listOf(ids[0]), compose.activity.editor.state.value.draft.graph.predecessors(ids[1])) }
        compose.onNodeWithContentDescription("Speichern").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle { assertEquals(setOf(ids[0], ids[2]), compose.activity.editor.state.value.draft.graph.predecessors(ids[1]).toSet()) }
        compose.onNodeWithContentDescription("Rückgängig").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle { assertEquals(listOf(ids[0]), compose.activity.editor.state.value.draft.graph.predecessors(ids[1])) }
    }
}
