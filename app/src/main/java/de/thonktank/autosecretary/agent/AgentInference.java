package de.thonktank.autosecretary.agent;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/** Generates one reply from a local conversation snapshot. */
public interface AgentInference {
    String turn(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day) throws IOException;

    default String answer(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day,
                          AtomicBoolean cancelled) throws IOException {
        return turn(history, day);
    }

    /** A null review routes a read-only question to the existing conversational path. */
    default AssistantReview review(List<AgentConversationStore.Message> history, AssistantReview previous,
                                   AtomicBoolean cancelled, BiConsumer<Integer, Integer> progress) throws IOException {
        return null;
    }

    default AssistantReview checkDuplicates(AssistantReview review) { return review; }

    default java.time.LocalDate today() { return java.time.LocalDate.now(); }

    default AssistantReview choose(AssistantReview review, int index, String choice) {
        throw new IllegalArgumentException("Auswahl nicht verfügbar.");
    }
}
