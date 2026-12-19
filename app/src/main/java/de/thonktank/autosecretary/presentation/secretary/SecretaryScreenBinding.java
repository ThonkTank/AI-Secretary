package de.thonktank.autosecretary.presentation.secretary;

import androidx.lifecycle.LifecycleOwner;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.presentation.legacy.LegacyStateFlowBinder;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Binds conversation updates only while the assistant tab is visible. */
public final class SecretaryScreenBinding implements SecretaryComposeHostView.Listener {
    private final SecretaryConversation model;
    private final Supplier<TodayUiModel> day;
    private final Consumer<String> openTask;
    private SecretaryComposeHostView view;
    private DayPalette palette;

    public SecretaryScreenBinding(LifecycleOwner owner, SecretaryViewModel model,
                                  Supplier<TodayUiModel> day,
                                  Consumer<String> openTask) {
        this.model = model.conversation;
        this.day = day;
        this.openTask = openTask;
        LegacyStateFlowBinder.observe(owner, this.model.state(), ignored -> render());
    }

    public void show(SecretaryComposeHostView view, DayPalette palette) {
        if (this.view != view) hide();
        this.view = view;
        this.palette = palette;
        render();
    }

    public void hide() {
        if (view != null) view.unbind();
        view = null;
    }

    private void render() {
        if (view == null) return;
        TodayUiModel current = day.get();
        var task = current.focus;
        if (task == null && !current.openTasks.isEmpty()) task = current.openTasks.get(0).detail;
        view.bind(model.state().getValue(), palette, this,
                task == null ? null : task.actionTarget.item.key(), task == null ? "" : task.title());
    }

    private String selectedExecution() {
        var focus = day.get().focus;
        return focus == null ? null : focus.actionTarget.item.key();
    }

    @Override public boolean onSend(String message) { return model.send(message, selectedExecution()); }
    @Override public void onRetry(String id) { model.retry(id, selectedExecution()); }
    @Override public void onLoadOlderMessages() { model.loadOlderMessages(); }
    @Override public void onConfirm(String id) { model.confirm(id); }
    @Override public void onReject(String id) { model.reject(id); }
    @Override public void onEditReview(de.thonktank.autosecretary.agent.ReviewEdit edit) { model.editReview(edit); }
    @Override public void onDecideReview(String id, int revision, boolean confirm) {
        model.decideReview(id, revision, confirm);
    }
    @Override public void onCancelAnalysis() { model.cancelAnalysis(); }
    @Override public void onOpenTask(String key) { openTask.accept(key); }
}
