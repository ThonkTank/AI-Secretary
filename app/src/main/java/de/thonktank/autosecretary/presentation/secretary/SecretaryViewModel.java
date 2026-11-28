package de.thonktank.autosecretary.presentation.secretary;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;
import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.agent.AgentConnectionStore;
import de.thonktank.autosecretary.agent.AgentConversationStore;
import de.thonktank.autosecretary.agent.AgentGatewayClient;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Owns the local conversation and is the only path from a confirmed proposal to task writes. */
public final class SecretaryViewModel extends ViewModel {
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
    private boolean busy;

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
        state = StateFlowKt.MutableStateFlow(SecretaryScreenState.empty(
                false, ""));
        worker.execute(() -> refresh(false, ""));
    }

    public StateFlow<SecretaryScreenState> state() { return state; }

    public void configure(String endpoint, String token) {
        runExclusive(() -> {
            connections.save(endpoint, token);
            refresh(false, "");
        });
    }

    public void send(String text, LocalDate date, TodayUiModel today) {
        String message = text == null ? "" : text.trim();
        if (message.isEmpty()) { publishError("Bitte zuerst eine Nachricht eingeben."); return; }
        if (message.length() > 4000) { publishError("Die Nachricht ist zu lang."); return; }
        if (!state.getValue().configured) { publishError("Bitte zuerst das Gateway verbinden."); return; }
        runExclusive(() -> {
            long now = System.currentTimeMillis();
            conversation.appendMessage(ids.nextId(), "user", message, now);
            requestReply(date, today);
        });
    }

    public void retry(String messageId, LocalDate date, TodayUiModel today) {
        runExclusive(() -> {
            List<AgentConversationStore.Message> history = conversation.messages();
            if (!history.isEmpty()) {
                AgentConversationStore.Message last = history.get(history.size() - 1);
                if ("user".equals(last.role) && last.id.equals(messageId)) {
                    requestReply(date, today);
                    return;
                }
            }
            refresh(false, "");
        });
    }

    private void requestReply(LocalDate date, TodayUiModel today) throws Exception {
        List<AgentConversationStore.Message> history = conversation.messages();
        String request = codec.request(history, catalog.loadAgentTaskCatalog.execute(), date, today);
        AgentJsonCodec.Turn turn = codec.response(
                gateway.turn(connections.connection(), request));
        String assistantId = ids.nextId();
        conversation.appendReply(assistantId, turn.message,
                turn.proposal == null ? null : turn.proposal.id,
                turn.proposal == null ? null : codec.proposal(turn.proposal), System.currentTimeMillis());
        refresh(false, "");
    }

    public void confirm(String proposalId) {
        resolveProposal(proposalId, true);
    }

    public void reject(String proposalId) {
        resolveProposal(proposalId, false);
    }

    private void resolveProposal(String id, boolean confirm) {
        runExclusive(() -> {
            String error = conversation.transact(() -> {
                AgentConversationStore.Proposal stored = conversation.proposal(id);
                if (stored == null || !"PENDING".equals(stored.status))
                    return "Der Vorschlag ist nicht mehr offen.";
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
                conversation.appendMessage(ids.nextId(), "system", message, now);
                return detail;
            });
            refresh(false, error);
        });
    }

    private void runExclusive(ThrowingRunnable action) {
        synchronized (lock) {
            if (busy) return;
            busy = true;
            state.setValue(state.getValue().withSending(true));
        }
        worker.execute(() -> {
            try { action.run(); }
            catch (Exception failure) {
                logger.error("SecretaryViewModel", "Agent action failed", failure);
                refresh(false, failure instanceof IllegalArgumentException
                        ? failure.getMessage() : "Der Sekretär ist gerade nicht erreichbar.");
            } finally {
                synchronized (lock) { busy = false; }
                if (state.getValue().sending)
                    refresh(false, state.getValue().error);
            }
        });
    }

    private void refresh(boolean sending, String error) {
        AgentTaskChangeSet pending = null;
        AgentConversationStore.Proposal proposal = conversation.pendingProposal();
        if (proposal != null) {
            try { pending = codec.proposal(proposal.payloadJson); }
            catch (RuntimeException invalid) {
                logger.error("SecretaryViewModel", "Stored proposal is invalid", invalid);
            }
        }
        String endpoint = connections.endpoint();
        state.setValue(new SecretaryScreenState(!endpoint.isEmpty(), endpoint,
                conversation.messages(), pending, sending, error));
    }

    private void publishError(String error) {
        SecretaryScreenState old = state.getValue();
        state.setValue(new SecretaryScreenState(old.configured, old.endpoint, old.messages,
                old.pendingProposal, false, error));
    }

    @Override protected void onCleared() { worker.shutdown(); }

    private interface ThrowingRunnable { void run() throws Exception; }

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
