package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;

public final class TodayActionTest {
    @Test public void choosingZeroDelayIsDifferentFromUsingTheDefault() {
        assertNull(new TodayAction.ToggleStep("step").delayMillis());
        assertNull(new TodayAction.StartFlowCandidate("candidate").delayMillis());
        assertNull(new TodayAction.CompleteFlowStep("runtime").delayMillis());
        assertEquals(Long.valueOf(0), new TodayAction.ToggleStep("step", 0L).delayMillis());
        assertEquals(Long.valueOf(0), new TodayAction.StartFlowCandidate("candidate", 0L).delayMillis());
        assertEquals(Long.valueOf(0), new TodayAction.CompleteFlowStep("runtime", 0L).delayMillis());
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.CompleteFlowStep("runtime", -1L));
    }

    @Test public void dragActionsKeepTheirOwnOrderAsTheGestureMoves() {
        var order = new ArrayList<>(List.of("a", "b"));
        var begin = new TodayAction.BeginReorder("a", order);
        java.util.Collections.reverse(order);
        var preview = new TodayAction.PreviewReorder("a", order);
        order.clear();

        assertEquals(List.of("a", "b"), begin.canonicalOrder());
        assertEquals(List.of("b", "a"), preview.previewOrder());
        assertThrows(UnsupportedOperationException.class, () -> preview.previewOrder().clear());
        assertNull(new TodayAction.DropReorder("a", "").beforeStepId());
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.BeginReorder("a", List.of(" ")));
    }

    @Test public void taskDropPreservesExecutionKindEvenWhenIdsMatch() {
        var source = TodayItemTarget.occurrence("same");
        var anchor = TodayItemTarget.flowTaskSheet("same");
        var action = new TodayAction.ReorderTask(source, anchor, false);
        assertNull(new TodayAction.Tomorrow(source, "").stepId());
        assertEquals(source.key(), action.source().key());
        assertEquals(anchor.key(), action.anchor().key());
    }

    @Test public void invalidInputIsRejectedBeforeDispatch() {
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.AdjustFlowWait("run", "", 0));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.AdjustFlowWait("run", "wait", -1));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.StartDurationTimer("step", "", 0));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.AdjustRepetition("step", 0));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.EditRepetition("step", -1));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.ConfirmEndDay(" "));
        assertThrows(IllegalArgumentException.class, () -> new TodayAction.SelectTask(null));
    }
}
