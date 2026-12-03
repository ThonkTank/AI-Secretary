package de.thonktank.autosecretary.presentation.secretary;

import androidx.lifecycle.LifecycleOwner;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.presentation.legacy.LegacyStateFlowBinder;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;

import java.time.LocalDate;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Binds conversation updates only while the assistant tab is visible. */
public final class SecretaryScreenBinding implements SecretaryComposeHostView.Listener {
    private final SecretaryViewModel model;
    private final Supplier<LocalDate> date;
    private final Supplier<TodayUiModel> day;
    private final Consumer<String> openTask;
    private SecretaryComposeHostView view;
    private DayPalette palette;

    public SecretaryScreenBinding(LifecycleOwner owner, SecretaryViewModel model,
                                  Supplier<LocalDate> date, Supplier<TodayUiModel> day,
                                  Consumer<String> openTask) {
        this.model = model;
        this.date = date;
        this.day = day;
        this.openTask = openTask;
        LegacyStateFlowBinder.observe(owner, model.state(), ignored -> render());
    }

    public void show(SecretaryComposeHostView view, DayPalette palette) {
        this.view = view;
        this.palette = palette;
        render();
    }

    public void hide() {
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

    @Override public void onSend(String message) { model.send(message, date.get(), selectedExecution()); }
    @Override public void onRetry(String id) { model.retry(id, date.get(), selectedExecution()); }
    @Override public void onLoadOlderMessages() { model.loadOlderMessages(); }
    @Override public void onConfirm(String id) { model.confirm(id); }
    @Override public void onReject(String id) { model.reject(id); }
    @Override public void onOpenTask(String key) { openTask.accept(key); }
}
