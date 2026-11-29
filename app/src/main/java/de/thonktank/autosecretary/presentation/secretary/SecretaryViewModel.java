package de.thonktank.autosecretary.presentation.secretary;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;
import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.agent.AgentConnectionStore;
import de.thonktank.autosecretary.agent.AgentConversationStore;
import de.thonktank.autosecretary.agent.AgentConversationStore.Message;
import de.thonktank.autosecretary.agent.AgentGatewayClient;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Owns the local conversation and is the only path from a confirmed proposal to task writes. */
public final class SecretaryViewModel extends ViewModel {
    private static final int PAGE_SIZE = 40;
    private static final String ACTION_FAILED = "Der Sekretär ist gerade nicht erreichbar.";
    private final AgentConversationStore conversation;
    private final CatalogUseCases catalog;
    private final AgentConnectionStore connections;
    private final AgentGatewayClient gateway;
    private final AgentJsonCodec codec;
    private final IdGenerator ids;
    private final AppLogger logger;
    private final ExecutorService worker;
    private final MutableStateFlow<SecretaryScreenState> state;
    private final Object lock = new Object();

    public SecretaryViewModel(AgentConversationStore conversation, CatalogUseCases catalog,
                       AgentConnectionStore connections, AgentGatewayClient gateway,
                       AgentJsonCodec codec, IdGenerator ids, AppLogger logger,
                       ExecutorService worker) {
        this.conversation = conversation;
        this.catalog = catalog;
        this.connections = connections;
        this.gateway = gateway;
        this.codec = codec;
        this.ids = ids;
        this.logger = logger;
        this.worker = worker;
        state = StateFlowKt.MutableStateFlow(SecretaryScreenState.empty(false, ""));
        worker.execute(() -> {
            publishPage(conversation.latestMessages(PAGE_SIZE + 1));
            refreshDetails("", false);
        });
    }

    public StateFlow<SecretaryScreenState> state() { return state; }

    public void configure(String endpoint, String token) {
        runExclusive(() -> {
            connections.save(endpoint, token);
            return "";
        });
    }

    public void loadOlderMessages() {
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            if (!current.hasOlderMessages || current.loadingOlderMessages || current.sending) return;
            state.setValue(current.withLoadingOlder(true, ""));
            long beforeSequence = current.messages.get(0).sequence;
            worker.execute(() -> {
                try {
                    publishPage(conversation.olderMessages(beforeSequence, PAGE_SIZE + 1));
                } catch (RuntimeException failure) {
                    logger.error("SecretaryViewModel", "Could not load older messages", failure);
                    synchronized (lock) {
                        state.setValue(state.getValue().withLoadingOlder(false,
                                "Ältere Nachrichten konnten nicht geladen werden."));
                    }
                }
            });
        }
    }

    public void send(String text, LocalDate date, TodayUiModel today) {
        String message = text == null ? "" : text.trim();
        if (message.isEmpty()) { publishError("Bitte zuerst eine Nachricht eingeben."); return; }
        if (message.length() > 4000) { publishError("Die Nachricht ist zu lang."); return; }
        if (!state.getValue().configured) { publishError("Bitte zuerst das Gateway verbinden."); return; }
        runExclusive(() -> {
            Message question = conversation.appendMessage(ids.nextId(), "user", message,
                    System.currentTimeMillis());
            publishMessage(question);
            requestReply(question.id, date, today);
            return "";
        });
    }

    public void retry(String messageId, LocalDate date, TodayUiModel today) {
        runExclusive(() -> {
            requestReply(messageId, date, today);
            return "";
        });
    }

    private void requestReply(String questionId, LocalDate date, TodayUiModel today) throws Exception {
        List<Message> history = conversation.latestMessages(AgentJsonCodec.MAX_HISTORY);
        if (history.isEmpty()) return;
        Message newest = history.get(history.size() - 1);
        if (!"user".equals(newest.role) || !newest.id.equals(questionId)) return;

        String request = codec.request(history, catalog.loadAgentTaskCatalog.execute(), date, today);
        AgentJsonCodec.Turn turn = codec.response(
                gateway.turn(connections.connection(), request));
        Message reply = conversation.appendReply(questionId, ids.nextId(), turn.message,
                turn.proposal == null ? null : turn.proposal.id,
                turn.proposal == null ? null : codec.proposal(turn.proposal), System.currentTimeMillis());
        if (reply != null) publishMessage(reply);
    }

    public void confirm(String proposalId) {
        resolveProposal(proposalId, true);
    }

    public void reject(String proposalId) {
        resolveProposal(proposalId, false);
    }

    private void resolveProposal(String id, boolean confirm) {
        runExclusive(() -> {
            ProposalResolution resolution = conversation.transact(() -> {
                AgentConversationStore.Proposal stored = conversation.proposal(id);
                if (stored == null || !"PENDING".equals(stored.status))
                    return new ProposalResolution(null, "Der Vorschlag ist nicht mehr offen.");
                String status = "REJECTED";
                String message = "Vorschlag verworfen.";
                String detail = "";
                if (confirm) {
                    AgentTaskChangeResult result = catalog.applyAgentTaskChangeSet.execute(
                            codec.proposal(stored.payloadJson));
                    status = result.status.name();
                    if (result.status == AgentTaskChangeResult.Status.APPLIED) {
                        message = "Die bestätigten Änderungen wurden gespeichert.";
                    } else {
                        detail = message = result.detail;
                    }
                }
                long now = System.currentTimeMillis();
                conversation.resolve(id, status, now);
                return new ProposalResolution(
                        conversation.appendMessage(ids.nextId(), "system", message, now), detail);
            });
            if (resolution.message != null) publishMessage(resolution.message);
            return resolution.error;
        });
    }

    private void runExclusive(AgentAction action) {
        synchronized (lock) {
            if (state.getValue().sending) return;
            state.setValue(state.getValue().withSending());
            worker.execute(() -> {
                String error;
                try {
                    error = action.run();
                } catch (Exception failure) {
                    logger.error("SecretaryViewModel", "Agent action failed", failure);
                    error = failure instanceof IllegalArgumentException ? failure.getMessage() : ACTION_FAILED;
                }
                refreshDetails(error, true);
            });
        }
    }

    private void refreshDetails(String error, boolean actionFinished) {
        SecretaryScreenState previous = state.getValue();
        String endpoint = previous.endpoint;
        AgentTaskChangeSet pending = previous.pendingProposal;
        try {
            String storedEndpoint = connections.endpoint();
            pending = readPendingProposal();
            endpoint = storedEndpoint;
        } catch (RuntimeException failure) {
            logger.error("SecretaryViewModel", "Could not refresh assistant details", failure);
            if (error == null || error.isEmpty()) error = "Die Assistentendaten konnten nicht geladen werden.";
        }
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            state.setValue(current.withDetails(endpoint, pending, error, !actionFinished && current.sending));
        }
    }

    private AgentTaskChangeSet readPendingProposal() {
        AgentConversationStore.Proposal proposal = conversation.pendingProposal();
        if (proposal == null) return null;
        try {
            return codec.proposal(proposal.payloadJson);
        } catch (RuntimeException invalid) {
            logger.error("SecretaryViewModel", "Stored proposal is invalid", invalid);
            return null;
        }
    }

    private void publishPage(List<Message> page) {
        boolean hasOlder = page.size() > PAGE_SIZE;
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            List<Message> joined = new ArrayList<>(page.subList(hasOlder ? 1 : 0, page.size()));
            joined.addAll(current.messages);
            state.setValue(current.withMessages(joined, hasOlder, false));
        }
    }

    private void publishMessage(Message message) {
        synchronized (lock) {
            SecretaryScreenState current = state.getValue();
            List<Message> messages = new ArrayList<>(current.messages);
            messages.add(message);
            state.setValue(current.withMessages(messages, current.hasOlderMessages,
                    current.loadingOlderMessages));
        }
    }

    private void publishError(String error) {
        synchronized (lock) {
            state.setValue(state.getValue().withError(error));
        }
    }

    @Override protected void onCleared() { worker.shutdown(); }

    private interface AgentAction { String run() throws Exception; }

    private static final class ProposalResolution {
        final Message message;
        final String error;

        ProposalResolution(Message message, String error) {
            this.message = message;
            this.error = error;
        }
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        public Factory(AppContainer container) { this.container = container; }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(SecretaryViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new SecretaryViewModel(container.agentConversation, container.catalog,
                    container.agentConnections, container.agentGateway, container.agentJson,
                    container.ids, container.logger, Executors.newSingleThreadExecutor());
        }
    }
}
