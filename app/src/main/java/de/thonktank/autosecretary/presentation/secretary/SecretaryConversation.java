package de.thonktank.autosecretary.presentation.secretary;

import de.thonktank.autosecretary.agent.AgentConversationStore;
import de.thonktank.autosecretary.agent.AgentConversationStore.Message;
import de.thonktank.autosecretary.agent.AgentInference;
import de.thonktank.autosecretary.agent.AssistantReview;
import de.thonktank.autosecretary.agent.ReviewCodec;
import de.thonktank.autosecretary.agent.ReviewEdit;
import java.util.concurrent.atomic.AtomicBoolean;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.agent.AssistantDay;
import de.thonktank.autosecretary.CurrentDayPreparation;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Owns the local conversation and is the only path from a confirmed proposal to task writes. */
public final class SecretaryConversation {
    private static final int MODEL_HISTORY_SIZE = 20;
    private static final int PAGE_SIZE = 40;
    private static final String ACTION_FAILED = "Der lokale Assistent konnte die Anfrage nicht abschließen.";
    private final AgentConversationStore conversation;
    private final CatalogUseCases catalog;
    private final CurrentDayPreparation currentDay;
    private final AgentInference inference;
    private final AgentJsonCodec codec;
    private final IdGenerator ids;
    private final AppLogger logger;
    private final ExecutorService worker;
    private final MutableStateFlow<SecretaryScreenState> state;
    private final Object lock = new Object();
    private int windows;
    private long historyGeneration;
    private AtomicBoolean activeAnalysis;

    public SecretaryConversation(AgentConversationStore conversation, CatalogUseCases catalog,
                                 CurrentDayPreparation currentDay, AgentInference inference,
                                 AgentJsonCodec codec, IdGenerator ids, AppLogger logger,
                                 ExecutorService worker) {
        this.conversation = conversation;
        this.catalog = catalog;
        this.currentDay = currentDay;
        this.inference = inference;
        this.codec = codec;
        this.ids = ids;
        this.logger = logger;
        this.worker = worker;
        state = StateFlowKt.MutableStateFlow(SecretaryScreenState.empty());
    }

    // Only the first window needs a bounded initial read. If a turn is running,
    // a replacement window observes that turn immediately, even during inference.
    void openWindow() {
        synchronized (lock) {
            if (++windows != 1 || state.getValue().sending) return;
            String previousError = state.getValue().error;
            runExclusive(() -> {
                publishPage(conversation.latestMessages(PAGE_SIZE + 1), true);
                return previousError;
            });
        }
    }

    void closeWindow() {
        synchronized (lock) {
            if (--windows != 0) return;
            historyGeneration++;
            var current = state.getValue();
            state.setValue(current.withMessages(tail(current.messages),
                    current.hasOlderMessages || current.messages.size() > PAGE_SIZE, false));
        }
    }

    private static List<Message> tail(List<Message> messages) {
        return messages.subList(Math.max(0, messages.size() - PAGE_SIZE), messages.size());
    }

    public StateFlow<SecretaryScreenState> state() { return state; }

    public void loadOlderMessages() {
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            if (windows == 0 || !current.hasOlderMessages || current.loadingOlderMessages || current.sending) return;
            long generation = historyGeneration;
            long before = current.messages.get(0).sequence;
            state.setValue(current.withLoadingOlder(true, ""));
            try {
                worker.execute(() -> {
                    try {
                        var page = conversation.olderMessages(before, PAGE_SIZE + 1);
                        synchronized (lock) {
                            if (generation == historyGeneration) publishPage(page, false);
                        }
                    } catch (RuntimeException failure) {
                        pagingFailed(generation, failure);
                    }
                });
            } catch (RejectedExecutionException failure) {
                pagingFailed(generation, failure);
            }
        }
    }

    private void pagingFailed(long generation, RuntimeException failure) {
        logger.error("SecretaryConversation", "Could not load older messages", failure);
        synchronized (lock) {
            if (generation == historyGeneration)
                state.setValue(state.getValue().withLoadingOlder(false,
                        "Ältere Nachrichten konnten nicht geladen werden."));
        }
    }

    public boolean send(String text, String selectedKey) {
        String message = text == null ? "" : text.trim();
        if (message.isEmpty()) { publishError("Bitte zuerst eine Nachricht eingeben."); return false; }
        if (message.length() > AssistantReview.MAX_INPUT) {
            publishError("Bitte teile die Nachricht in Abschnitte mit maximal 100.000 Zeichen auf.");
            return false;
        }
        return runExclusive(() -> {
            Message question = conversation.appendMessage(ids.nextId(), "user", message,
                    System.currentTimeMillis());
            publishMessage(question);
            requestReply(question.id, selectedKey);
            return "";
        });
    }

    public void retry(String messageId, String selectedKey) {
        runExclusive(() -> {
            requestReply(messageId, selectedKey);
            return "";
        });
    }

    private void requestReply(String questionId, String selectedKey) throws Exception {
        List<Message> history = conversation.latestMessages(MODEL_HISTORY_SIZE);
        Message newest = history.isEmpty() ? null : history.get(history.size() - 1);
        if (newest == null || !"user".equals(newest.role) || !newest.id.equals(questionId)) {
            var visible = state.getValue().messages;
            if (newest == null || visible.isEmpty() || !newest.id.equals(visible.get(visible.size() - 1).id))
                publishPage(conversation.latestMessages(PAGE_SIZE + 1), true);
            return;
        }

        Supplier<AssistantDay> day = new Supplier<>() {
            private AssistantDay snapshot;
            @Override public AssistantDay get() {
                if (snapshot == null) snapshot = AssistantDay.from(currentDay.readCurrent(), selectedKey);
                return snapshot;
            }
        };
        AssistantReview prior = state.getValue().review;
        AtomicBoolean token = new AtomicBoolean();
        synchronized (lock) { activeAnalysis = token; }
        AssistantReview review;
        String answer;
        try {
            review = inference.review(history, prior, token, new AgentInference.Progress() {
                private String section;

                @Override public void accept(Integer completed, Integer total) {
                    section = "Abschnitt " + (completed + 1) + " von " + total;
                    show(total == 0 ? "Modell wird geladen …" :
                            completed >= total ? "Vorschläge werden geprüft …" : section);
                }

                @Override public void onInput(int percent) {
                    show(section + (percent < 100 ? " · Einlesen " + percent + " %" : " · Auswertung …"));
                }

                private void show(String status) {
                    synchronized (lock) {
                        if (token != activeAnalysis || token.get()) return;
                        var current = state.getValue();
                        state.setValue(current.withReview(current.review, status));
                    }
                }
            });
            answer = review == null ? answerText(inference.answer(history, day, token)) : null;
        } catch (Exception failure) {
            if (token.get()) throw new IllegalArgumentException("Verarbeitung abgebrochen.");
            throw failure;
        } finally {
            synchronized (lock) { activeAnalysis = null; }
        }
        if (token.get()) throw new IllegalArgumentException("Verarbeitung abgebrochen.");
        if (review != null) {
            String payload = ReviewCodec.encode(review);
            Message reply = conversation.transact(() -> {
                if (prior != null) replaceReview(prior, payload);
                Message appended = conversation.appendReply(questionId, ids.nextId(), review.message(),
                        prior == null ? review.getId() : null, prior == null ? payload : null,
                        System.currentTimeMillis());
                if (appended == null) throw new IllegalArgumentException("Die Unterhaltung wurde inzwischen geändert.");
                return appended;
            });
            publishMessage(reply);
            return;
        }
        Message reply = conversation.appendReply(questionId, ids.nextId(), answer,
                null, null, System.currentTimeMillis());
        if (reply != null) publishMessage(reply);
        else publishPage(conversation.latestMessages(PAGE_SIZE + 1), true);
    }

    private static String answerText(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty() || text.length() > 8_000)
            throw new IllegalArgumentException("Ungültiges Feld: message");
        return text;
    }

    public void confirm(String proposalId) {
        resolveProposal(proposalId, true, -1);
    }

    public void cancelAnalysis() {
        synchronized (lock) {
            if (activeAnalysis != null) activeAnalysis.set(true);
        }
    }

    private void replaceReview(AssistantReview expected, String payload) {
        var stored = conversation.proposal(expected.getId());
        if (stored == null || !"PENDING".equals(stored.status)
                || ReviewCodec.decode(stored.payloadJson).getRevision() != expected.getRevision()
                || !conversation.replaceDraft(stored.id, stored.payloadJson, payload))
            throw new IllegalArgumentException("Die Vorschau wurde inzwischen geändert.");
    }

    public void editReview(ReviewEdit edit) {
        runExclusive(() -> {
            AssistantReview expected = state.getValue().review;
            AssistantReview changed = edit.apply(expected, inference);
            replaceReview(expected, ReviewCodec.encode(changed));
            return "";
        });
    }

    public void decideReview(String id, int revision, boolean confirm) {
        resolveProposal(id, confirm, revision);
    }

    public void reject(String proposalId) {
        resolveProposal(proposalId, false, -1);
    }

    private void resolveProposal(String id, boolean confirm, int revision) {
        runExclusive(() -> {
            ProposalResolution resolution = conversation.transact(() -> {
                AgentConversationStore.Proposal stored = conversation.proposal(id);
                if (stored == null || !"PENDING".equals(stored.status))
                    return new ProposalResolution(null, "Der Vorschlag ist nicht mehr offen.");
                AssistantReview review = ReviewCodec.isReview(stored.payloadJson)
                        ? ReviewCodec.decode(stored.payloadJson) : null;
                if (review != null && (!id.equals(review.getId()) || review.getRevision() != revision))
                    return new ProposalResolution(null, "Bitte prüfe die aktuelle Vorschau.");
                String status = "REJECTED";
                String message = "Vorschlag verworfen.";
                String detail = "";
                if (confirm) {
                    if (review != null) {
                        AssistantReview checked = inference.checkDuplicates(review);
                        if (!checked.equals(review)) {
                            replaceReview(review, ReviewCodec.encode(checked.nextRevision()));
                            return new ProposalResolution(null, "Die möglichen Duplikate haben sich geändert. Bitte prüfe die Vorschau.");
                        }
                    }
                    AgentTaskChangeSet selected = review == null ? codec.proposal(stored.payloadJson)
                            : review.changeSet(inference.today());
                    AgentTaskChangeResult result = catalog.applyAgentTaskChangeSet.execute(selected);
                    status = result.status.name();
                    if (result.status == AgentTaskChangeResult.Status.APPLIED) {
                        message = "Die bestätigten Änderungen wurden gespeichert.";
                    } else if (review != null) {
                        return new ProposalResolution(null, result.detail);
                    } else {
                        detail = message = result.detail;
                    }
                }
                long now = System.currentTimeMillis();
                if (!conversation.resolve(id, status, now))
                    throw new IllegalStateException("Proposal decision was not persisted");
                return new ProposalResolution(
                        conversation.appendMessage(ids.nextId(), "system", message, now), detail);
            });
            if (resolution.message != null) {
                if (confirm && revision >= 0) {
                    try { currentDay.prepare(); }
                    catch (RuntimeException failure) {
                        logger.error("SecretaryConversation", "Saved but day refresh failed", failure);
                    }
                }
                synchronized (lock) {
                    var current = state.getValue();
                    if (current.review != null && id.equals(current.review.getId()))
                        state.setValue(current.withReview(null, ""));
                    if (current.pendingProposal != null && id.equals(current.pendingProposal.id))
                        state.setValue(current.withDetails(null, "", true));
                    publishMessage(resolution.message);
                }
            }
            return resolution.error;
        });
    }

    private boolean runExclusive(AgentAction action) {
        synchronized (lock) {
            if (windows == 0 || state.getValue().sending) return false;
            state.setValue(state.getValue().withSending());
            try {
                worker.execute(() -> {
                    String error = ACTION_FAILED;
                    try {
                        error = action.run();
                    } catch (Exception failure) {
                        logger.error("SecretaryConversation", "Agent action failed", failure);
                        error = failure instanceof IllegalArgumentException || failure instanceof java.io.IOException
                                ? failure.getMessage() : ACTION_FAILED;
                        if (error == null || error.trim().isEmpty()) error = ACTION_FAILED;
                    } finally {
                        refreshDetails(error);
                    }
                });
                return true;
            } catch (RejectedExecutionException failure) {
                logger.error("SecretaryConversation", "Worker rejected action", failure);
                var current = state.getValue();
                state.setValue(current.withDetails(current.pendingProposal, ACTION_FAILED, false));
                return false;
            }
        }
    }

    private void refreshDetails(String error) {
        SecretaryScreenState previous = state.getValue();
        AgentTaskChangeSet pending = previous.pendingProposal;
        AssistantReview review = previous.review;
        try {
            var stored = conversation.pendingProposal();
            if (stored != null && ReviewCodec.isReview(stored.payloadJson)) {
                review = ReviewCodec.decode(stored.payloadJson);
                pending = null;
            } else {
                pending = readPendingProposal(stored);
                review = null;
            }
        } catch (Exception failure) {
            logger.error("SecretaryConversation", "Could not refresh assistant details", failure);
            if (error == null || error.isEmpty()) error = "Die Assistentendaten konnten nicht geladen werden.";
        }
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            state.setValue(current.withDetails(pending, error, false).withReview(review, ""));
        }
    }

    private AgentTaskChangeSet readPendingProposal(AgentConversationStore.Proposal proposal) {
        if (proposal == null) return null;
        try {
            return codec.proposal(proposal.payloadJson);
        } catch (RuntimeException invalid) {
            logger.error("SecretaryConversation", "Stored proposal is invalid", invalid);
            return null;
        }
    }

    private void publishPage(List<Message> page, boolean replace) {
        boolean hasOlder = page.size() > PAGE_SIZE;
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            List<Message> joined = new ArrayList<>(page.subList(hasOlder ? 1 : 0, page.size()));
            if (!replace) joined.addAll(current.messages);
            state.setValue(current.withMessages(joined, hasOlder, false));
        }
    }

    private void publishMessage(Message message) {
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            List<Message> messages = new ArrayList<>(current.messages);
            messages.add(message);
            boolean trim = windows == 0 && messages.size() > PAGE_SIZE;
            state.setValue(current.withMessages(trim ? tail(messages) : messages,
                    trim || current.hasOlderMessages, current.loadingOlderMessages));
        }
    }

    private void publishError(String error) {
        synchronized (lock) {
            state.setValue(state.getValue().withError(error));
        }
    }

    private interface AgentAction { String run() throws Exception; }

    private static final class ProposalResolution {
        final Message message;
        final String error;

        ProposalResolution(Message message, String error) {
            this.message = message;
            this.error = error;
        }
    }
}
