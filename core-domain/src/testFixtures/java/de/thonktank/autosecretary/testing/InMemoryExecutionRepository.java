package de.thonktank.autosecretary.testing;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.TaskDefinitions;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.FlowProgression;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.domain.usecase.TodayExecution;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.OpenWork;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.SettlementCandidate;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.repository.CatalogReader;
import de.thonktank.autosecretary.domain.repository.CompletionCatalog;
import de.thonktank.autosecretary.domain.repository.DefinitionCatalog;
import de.thonktank.autosecretary.domain.repository.PlanningCatalog;
import de.thonktank.autosecretary.domain.repository.FlowOfferRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.steps.StepPositionCompaction;
import de.thonktank.autosecretary.domain.repository.OccurrenceRepository;
import de.thonktank.autosecretary.domain.repository.RewardRepository;
import de.thonktank.autosecretary.domain.repository.ComboDecayRepository;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.today.TodayStepPositionUpdate;

import de.thonktank.autosecretary.domain.repository.FlowRunReader;
import de.thonktank.autosecretary.domain.repository.FlowSheetReader;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.LoadTodayQueue;
import de.thonktank.autosecretary.domain.repository.TodayQueueReader;
import de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Cross-use-case execution store for completion acceptance tests. Management use cases use
 * focused schedule/step doubles and cannot reach this aggregate by accident.
 */
public final class InMemoryExecutionRepository implements OccurrenceRepository, RewardRepository, ComboDecayRepository,
        CatalogReader, CompletionCatalog, DefinitionCatalog, PlanningCatalog, ExecutionStepRepository {
    public final ExecutionStepRepository steps = this;
    public final StepTemplateRepository stepTemplates = adapter(StepTemplateRepository.class);
    public final OccurrenceRepository today = this;
    public final RewardRepository rewards = this;
    public final TodayPlacementRepository placements = adapter(TodayPlacementRepository.class);
    public final FlowOfferRepository flows = adapter(FlowOfferRepository.class);
    public final TransactionRunner transactions = adapter(TransactionRunner.class);
    private Map<TaskId, Task> tasks = new LinkedHashMap<>();
    private Map<String, TaskStepTemplate> templates = new LinkedHashMap<>();
    private Map<String, TaskScheduleEntry> schedule = new LinkedHashMap<>();
    private Map<String, Occurrence> occurrences = new LinkedHashMap<>();
    private Map<String, OccurrenceStep> occurrenceSteps = new LinkedHashMap<>();
    private Map<String, ComboProgress> combos = new LinkedHashMap<>();
    private Map<String, RewardBooking> bookings = new LinkedHashMap<>();
    private Map<String, ComboObligation> comboObligations = new LinkedHashMap<>();
    private Map<String, ComboDecayEvent> comboDecayEvents = new LinkedHashMap<>();
    private int xp;

    public void pruneTodayPlacements() { /* This execution fixture has no placements. */ }

    public Set<String> hiddenToday(LocalDate day) { return java.util.Collections.emptySet(); }

    public TaskDefinitions definitions(Clock clock, IdGenerator ids) {
        return new TaskDefinitions(this, stepTemplates, today, transactions, clock, ids);
    }

    public TodayExecution execution(Clock clock) {
        return execution(clock, ComboPolicySource.defaults());
    }

    public TodayExecution execution(Clock clock, ComboPolicySource policies) {
        return new TodayExecution(this, steps, today, placements, transactions, clock,
                new RewardAccounting(this, rewards, policies), FlowProgression.NONE, StepExecutionService.RestPause.NONE);
    }

    public LoadDashboard dashboard() {
        LoadGraphFlowSheets graph = new LoadGraphFlowSheets(steps, rewards, adapter(FlowSheetReader.class), ids -> List.of(),
                adapter(FlowRunReader.class));
        return new LoadDashboard(this, steps, today, rewards, placements, transactions, graph,
                new LoadTodayQueue(adapter(TodayQueueReader.class), placements, graph));
    }

    private <T> T adapter(Class<T> port) {
        Object value = Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[]{port},
                (proxy, method, arguments) -> invokePort(port, proxy, method, arguments));
        return port.cast(value);
    }

    private Object invokePort(Class<?> port, Object proxy, Method method, Object[] arguments)
            throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            if ("toString".equals(method.getName())) return port.getSimpleName() + "Fake";
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("equals".equals(method.getName())) return proxy == arguments[0];
        }
        try {
            Method implementation = getClass().getMethod(method.getName(), method.getParameterTypes());
            return implementation.invoke(this, arguments);
        } catch (NoSuchMethodException missing) {
            if (List.class.isAssignableFrom(method.getReturnType())) return new ArrayList<>();
            if (method.getReturnType() == boolean.class) return false;
            if (method.getReturnType() == void.class)
                throw new UnsupportedOperationException(port.getSimpleName() + '.'
                        + method.getName() + " is not supported by this test fixture");
            return null;
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    // This fixture does not support deferrals. Room tests exercise persisted markers.
    public Set<String> preservedOccurrenceIds() { return java.util.Collections.emptySet(); }

    public void trackOccurrences(List<String> ids) { }

    public void trackExecution(TransactionRunner.Owner owner, String id) { }

    public <T> T inExecutionTransaction(TransactionRunner.Owner owner, String id, TransactionRunner.Transaction<T> operation) {
        return inTransaction(operation);
    }

    public synchronized <T> T inTransaction(TransactionRunner.Transaction<T> operation) {
        Snapshot before = snapshot();
        try {
            return operation.execute();
        } catch (RuntimeException | Error failure) {
            restore(before);
            throw failure;
        }
    }

    public synchronized void insertTask(Task task) {
        if (tasks.putIfAbsent(task.id, task) != null)
            throw new IllegalStateException("Duplicate task ID: " + task.id.value);
    }
    public synchronized void updateNote(TaskId id, String note) {
        Task t = tasks.get(id);
        updateDetails(t, t.calendar, t.estimatedMinutes, t.deadlineOn, note);
    }
    public synchronized void updateEstimate(TaskId id, Integer minutes) {
        Task t = tasks.get(id);
        updateDetails(t, t.calendar, minutes, t.deadlineOn, t.note);
    }
    public synchronized void updateCalendar(TaskCalendar calendar, LocalDate deadline) {
        Task t = tasks.get(calendar.id);
        updateDetails(t, calendar, t.estimatedMinutes, deadline, t.note);
    }
    private void updateDetails(Task t, TaskCalendar calendar, Integer minutes, LocalDate deadline, String note) {
        updateTask(new Task(calendar, t.title, t.ongoing, t.conditionText, t.conditionDone, t.archived,
                t.lastScheduledOn, t.lastCompletedOn, t.catalogOrder, t.hasCompletedOccurrence,
                minutes, deadline, note, t.priority));
    }
    private void updateTask(Task task) { tasks.put(task.id, task); }
    public synchronized void updatePlanningProgress(List<TaskCalendar> calendars) {
        for (var planned : calendars) updateTask(tasks.get(planned.id).withPlanningProgress(planned));
    }
    public synchronized void updateCompletion(Task task) {
        Task current = tasks.get(task.id);
        if (task.conditionDone != current.conditionDone)
            current = task.conditionDone ? current.closeCondition(task.lastCompletedOn) : current.reopenCondition();
        updateTask(current.withOccurrenceState(task.archived, task.lastScheduledOn, task.lastCompletedOn,
                task.hasCompletedOccurrence));
    }
    public synchronized void updatePriority(TaskId id, TaskPriority priority) {
        if (tasks.containsKey(id)) updateTask(tasks.get(id).withPriority(priority));
    }
    public synchronized List<TaskOrdering.Entry> catalogOrder() {
        return tasks.values().stream().map(task ->
                new TaskOrdering.Entry(task.id, task.priority, task.catalogOrder)).toList();
    }
    public synchronized void updateCatalogOrder(TaskId id, long order) {
        updateTask(tasks.get(id).withCatalogOrder(order));
    }
    public synchronized void renameTask(TaskId id, String title) {
        Task current = tasks.get(id);
        updateTask(current.edit(title, current.catalogOrder));
    }
    public synchronized void archiveOnce(List<TaskId> ids) {
        for (TaskId id : ids) {
            Task task = tasks.get(id);
            updateTask(task.afterPlanning(null, 0).withOccurrenceState(true, task.lastScheduledOn,
                    task.lastCompletedOn, task.hasCompletedOccurrence));
        }
    }
    public synchronized List<TaskCalendar> activeCalendars() {
        return activeTasks().stream().map(task -> task.calendar).toList();
    }
    public synchronized List<TaskScheduleEntry> activePlacements() {
        return schedule.values().stream().filter(entry -> {
            Task task = tasks.get(entry.taskId);
            return !task.archived && !task.conditionDone;
        }).toList();
    }
    public synchronized Task findTask(TaskId id) { return tasks.get(id); }
    public synchronized List<Task> activeTasks() {
        List<Task> result = new ArrayList<>();
        for (Task task : tasks.values()) if (!task.archived && !task.conditionDone) result.add(task);
        return result;
    }
    public synchronized long maxCatalogOrder() {
        return tasks.values().stream().mapToLong(task -> task.catalogOrder).max().orElse(0);
    }
    public synchronized List<TodayQueueReader.Open> openTasks() {
        var result = new ArrayList<TodayQueueReader.Open>();
        for (var row : openOccurrences()) {
            Task task = tasks.get(row.taskId);
            if (row.kind != OccurrenceKind.FLOW_STEP && task.kind == TaskKind.TASK && !task.archived && !task.conditionDone)
                result.add(new TodayQueueReader.Open(row.id, row.taskId, row.slot, row.scheduledOn,
                        row.sortOrder, task.calendar.missedOccurrenceMode));
        }
        return result;
    }

    public synchronized Map<TaskId, TaskSlot> ongoingTasks() {
        var result = new LinkedHashMap<TaskId, TaskSlot>();
        var plan = new de.thonktank.autosecretary.domain.model.TaskSchedule(scheduleEntries());
        for (Task task : activeTasks()) if (task.ongoing) result.put(task.id, plan.primary(task.id).slot);
        return result;
    }

    public synchronized Map<TaskId, Task> actionableFlows(LocalDate day) {
        // This fixture stores neither pending starts nor graph runs.
        return Map.of();
    }

    public synchronized List<Task> dashboardExtras(LocalDate day) {
        return tasks.values().stream().filter(task -> task.archived ? day.equals(task.lastCompletedOn)
                : !task.conditionDone && task.ongoing && !task.conditionText.isEmpty()).toList();
    }
    public synchronized List<Task> tasksFor(List<TaskId> ids) {
        return ids.stream().distinct().map(tasks::get).filter(java.util.Objects::nonNull).toList();
    }
    public synchronized List<Task> allTasks() { return new ArrayList<>(tasks.values()); }
    public synchronized void deleteTask(TaskId id) {
        tasks.remove(id);
        templates.values().removeIf(value -> value.taskId.equals(id));
        schedule.values().removeIf(value -> value.taskId.equals(id));
        Set<String> occurrenceIds = new HashSet<>();
        occurrences.values().removeIf(value -> {
            boolean remove = value.taskId.equals(id);
            if (remove) occurrenceIds.add(value.id);
            return remove;
        });
        occurrenceSteps.values().removeIf(value -> occurrenceIds.contains(value.occurrenceId));
        bookings.values().removeIf(value -> occurrenceIds.contains(value.effectiveOccurrenceId)
                || (value.occurrenceStepId != null && !occurrenceSteps.containsKey(value.occurrenceStepId)));
        combos.values().removeIf(value -> value.taskId.equals(id));
        comboObligations.values().removeIf(value -> value.taskId.equals(id));
    }

    public synchronized void insertTemplates(List<TaskStepTemplate> values) {
        Set<String> ids = new HashSet<>();
        for (TaskStepTemplate value : values) {
            if (templates.containsKey(value.id) || !ids.add(value.id))
                throw new IllegalStateException("Duplicate step template ID: " + value.id);
        }
        for (TaskStepTemplate value : values) templates.put(value.id, value);
    }
    public synchronized void updateTemplates(List<TaskStepTemplate> values) {
        for (TaskStepTemplate value : values) {
            if (!templates.containsKey(value.id)) throw new IllegalStateException("Missing template " + value.id);
            updateTemplate(value);
        }
    }
    public synchronized void deleteTemplates(List<String> ids) {
        for (String id : ids) templates.remove(id);
    }
    private void updateTemplate(TaskStepTemplate template) {
        templates.put(template.id, template);
    }
    public synchronized List<TaskStepTemplate> templates(TaskId taskId) {
        List<TaskStepTemplate> result = new ArrayList<>();
        for (TaskStepTemplate value : templates.values())
            if (value.taskId.equals(taskId)) result.add(value);
        result.sort(Comparator.comparingInt(value -> value.position));
        return result;
    }
    public synchronized List<TaskStepTemplate> allTemplates() {
        return templatesFor(new ArrayList<>(tasks.keySet()));
    }
    public synchronized List<TaskStepTemplate> planningTemplatesFor(List<TaskId> taskIds) {
        return templatesFor(taskIds);
    }
    public synchronized List<TaskStepTemplate> templatesFor(List<TaskId> taskIds) {
        Set<TaskId> selected = new HashSet<>(taskIds);
        List<TaskStepTemplate> result = new ArrayList<>();
        for (TaskStepTemplate value : templates.values())
            if (selected.contains(value.taskId)) result.add(value);
        result.sort(Comparator.comparing((TaskStepTemplate value) -> value.taskId.value)
                .thenComparingInt(value -> value.position));
        return result;
    }
    public synchronized void insertScheduleEntries(List<TaskScheduleEntry> values) {
        for (TaskScheduleEntry value : values) {
            if (schedule.containsKey(value.id) || schedule.values().stream().anyMatch(
                    existing -> existing.taskId.equals(value.taskId) && existing.slot == value.slot))
                throw new IllegalStateException("Duplicate placement: " + value.id);
            schedule.put(value.id, value);
        }
    }
    public synchronized void deleteScheduleEntry(String id) { schedule.remove(id); }
    public synchronized long maxScheduleOrder(TaskSlot slot) {
        return schedule.values().stream().filter(entry -> entry.slot == slot)
                .mapToLong(entry -> entry.displayOrder).max().orElse(0);
    }
    public synchronized List<TaskScheduleEntry> scheduleEntries() {
        List<TaskScheduleEntry> result = new ArrayList<>(schedule.values());
        result.sort(scheduleOrder());
        return result;
    }
    public synchronized List<TaskScheduleEntry> scheduleEntries(TaskId taskId) {
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskScheduleEntry value : schedule.values())
            if (value.taskId.equals(taskId)) result.add(value);
        result.sort(scheduleOrder());
        return result;
    }
    public synchronized TaskScheduleEntry findScheduleEntry(String id) {
        return schedule.get(id);
    }
    public synchronized List<TaskScheduleEntry> scheduleEntries(TaskSlot slot) {
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskScheduleEntry value : schedule.values())
            if (value.slot == slot) result.add(value);
        result.sort(scheduleOrder());
        return result;
    }
    public synchronized List<TaskScheduleEntry> scheduleEntriesFor(List<TaskId> taskIds) {
        Set<TaskId> selected = new HashSet<>(taskIds);
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskScheduleEntry value : schedule.values())
            if (selected.contains(value.taskId)) result.add(value);
        result.sort(scheduleOrder());
        return result;
    }

    public synchronized void insertOccurrences(List<Occurrence> values) {
        values.forEach(this::insertOccurrence);
    }

    public synchronized void insertOccurrence(Occurrence occurrence) {
        occurrences.putIfAbsent(occurrence.id, occurrence);
    }
    public synchronized void updateOccurrenceState(Occurrence next) {
        Occurrence current = occurrences.get(next.id);
        occurrences.put(next.id, new Occurrence(current.id, current.taskId, current.scheduledOn,
                current.slot, next.state, current.sortOrder, next.completedOn, current.kind,
                current.sourceKey, current.flowRunId, current.flowExecutionSequence));
    }
    public synchronized void markMissed(List<String> ids) {
        for (String id : ids) updateOccurrenceState(occurrences.get(id).missed());
    }
    public synchronized void harvestCondition(Occurrence next) {
        Occurrence current = occurrences.get(next.id);
        occurrences.put(next.id, new Occurrence(current.id, current.taskId, current.scheduledOn,
                current.slot, next.state, current.sortOrder, next.completedOn, OccurrenceKind.CONDITION,
                next.sourceKey, current.flowRunId, current.flowExecutionSequence));
    }
    public synchronized Occurrence findOccurrence(String id) {
        return occurrences.get(id);
    }
    public synchronized List<Occurrence> openOccurrences(TaskId taskId) {
        List<Occurrence> result = new ArrayList<>();
        for (Occurrence value : occurrences.values())
            if (value.taskId.equals(taskId) && value.state == OccurrenceState.OPEN)
                result.add(value);
        result.sort(Comparator.comparing((Occurrence value) -> value.scheduledOn)
                .thenComparingInt(value -> value.slot.rank));
        return result;
    }
    public synchronized Occurrence openOccurrence(TaskId taskId, TaskSlot slot) {
        for (Occurrence value : openOccurrences(taskId))
            if (value.slot == slot) return value;
        return null;
    }
    public synchronized Occurrence openOccurrence(TaskId taskId) {
        for (Occurrence value : occurrences.values())
            if (value.taskId.equals(taskId) && value.state == OccurrenceState.OPEN) return value;
        return null;
    }
    public synchronized boolean hasOpenOccurrenceIncludingFlow(TaskId taskId, TaskSlot slot) {
        return openOccurrences().stream().anyMatch(row -> row.taskId.equals(taskId) && row.slot == slot);
    }
    public synchronized List<SettlementCandidate> settlementCandidates(LocalDate day) {
        return openOccurrences().stream()
                .filter(row -> row.kind != OccurrenceKind.FLOW_STEP && row.scheduledOn.isBefore(day))
                .map(row -> new SettlementCandidate(row, false)).toList();
    }
    public synchronized List<Occurrence> openOccurrences() {
        return byState(OccurrenceState.OPEN);
    }
    public synchronized OpenWork openWork() {
        var open = new OpenWork();
        for (Occurrence row : openOccurrences())
            open.include(row.taskId, row.slot, row.scheduledOn, row.sortOrder);
        return open;
    }

    public synchronized List<Occurrence> planningOccurrences(LocalDate day) {
        return allOccurrences();
    }

    public synchronized List<Occurrence> pendingAccumulatedCarries(LocalDate day) {
        Set<String> sources = new java.util.HashSet<>();
        for (Occurrence row : occurrences.values()) sources.add(row.sourceKey);
        return occurrences.values().stream()
                .filter(row -> row.state == OccurrenceState.ENDED_FOR_TODAY && row.completedOn.isBefore(day))
                .filter(row -> !sources.contains("carry:" + row.id))
                .filter(row -> {
                    Task task = tasks.get(row.taskId);
                    return task != null && !task.archived && !task.conditionDone
                            && task.calendar.missedOccurrenceMode == de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE;
                }).toList();
    }

    public synchronized List<Occurrence> allOccurrences() {
        return new ArrayList<>(occurrences.values());
    }
    public synchronized List<Occurrence> occurrences(TaskId taskId) {
        List<Occurrence> result = new ArrayList<>();
        for (Occurrence value : occurrences.values())
            if (value.taskId.equals(taskId)) result.add(value);
        return result;
    }
    public synchronized Occurrence earliestOpenOccurrence(TaskId taskId) {
        return occurrences(taskId).stream().filter(value -> value.state == OccurrenceState.OPEN)
                .min(Comparator.comparing(value -> value.scheduledOn)).orElse(null);
    }
    public synchronized Map<TaskId, ScheduleProjector.Input> scheduleInputs(List<TaskId> ids) {
        Map<TaskId, ScheduleProjector.Input> result = new LinkedHashMap<>();
        for (TaskId id : ids) {
            var rows = occurrences(id).stream().filter(row -> row.kind != OccurrenceKind.FLOW_STEP).toList();
            var latest = rows.stream().filter(row -> row.state.isHarvested())
                    .max(Comparator.comparing((Occurrence row) -> row.completedOn)
                            .thenComparing(row -> row.scheduledOn)).orElse(null);
            result.put(id, new ScheduleProjector.Input(rows.stream().anyMatch(row -> row.state == OccurrenceState.OPEN),
                    latest == null ? null : latest.scheduledOn, latest == null ? null : latest.completedOn));
        }
        return result;
    }
    public synchronized TodayQueue.AccumulatedSlots endedSlots(LocalDate day) {
        var slots = new TodayQueue.AccumulatedSlots();
        for (var row : completedOccurrences(day))
            if (row.state == OccurrenceState.ENDED_FOR_TODAY) slots.ended(row.taskId.value, row.slot);
        return slots;
    }

    public synchronized List<Occurrence> completedOccurrences(LocalDate date) {
        List<Occurrence> result = new ArrayList<>();
        for (Occurrence value : occurrences.values())
            if (value.state.isClosedForHistory() && date.equals(value.completedOn))
                result.add(value);
        return result;
    }

    // This fixture has no running graphs.
    @Override public Set<String> openFlowOfferIds(List<String> runtimeStepIds) { return Set.of(); }
    @Override public Map<String, OccurrenceStep> openFlowOffers(List<String> runtimeStepIds) { return Map.of(); }

    @Override public synchronized void insertOccurrenceSteps(List<OccurrenceStep> values) {
        Set<String> ids = new HashSet<>();
        for (OccurrenceStep value : values) {
            if (occurrenceSteps.containsKey(value.id) || !ids.add(value.id))
                throw new IllegalStateException("Duplicate occurrence step ID: " + value.id);
        }
        for (OccurrenceStep value : values) occurrenceSteps.put(value.id, value);
    }
    public synchronized List<OccurrenceStep> occurrenceSteps(String occurrenceId) {
        List<OccurrenceStep> result = new ArrayList<>();
        for (OccurrenceStep value : occurrenceSteps.values())
            if (value.occurrenceId.equals(occurrenceId)) result.add(value);
        result.sort(Comparator.comparingInt(value -> value.position));
        return result;
    }
    public synchronized Map<String, List<OccurrenceStep>> carrySources(List<String> ids) {
        Map<String, List<OccurrenceStep>> result = new LinkedHashMap<>();
        for (String id : ids) {
            var all = occurrenceSteps(id);
            var open = all.stream().filter(step -> !step.done).toList();
            if (all.isEmpty() || !open.isEmpty()) result.put(id, open);
        }
        return result;
    }

    public synchronized Map<String, List<OpenStepOrder.Entry>> retainedStepOrders(List<String> ids) {
        Map<String, List<OpenStepOrder.Entry>> result = new LinkedHashMap<>();
        for (var step : occurrenceStepsFor(ids))
            result.computeIfAbsent(step.occurrenceId, ignored -> new ArrayList<>())
                    .add(new OpenStepOrder.Entry(step.id, step.sourceTemplateId, step.position, 0));
        return result;
    }

    public synchronized List<OccurrenceStep> occurrenceStepsFor(
            List<String> occurrenceIds) {
        Set<String> selected = new HashSet<>(occurrenceIds);
        List<OccurrenceStep> result = new ArrayList<>();
        for (OccurrenceStep value : occurrenceSteps.values())
            if (selected.contains(value.occurrenceId)) result.add(value);
        result.sort(Comparator.comparing((OccurrenceStep value) -> value.occurrenceId)
                .thenComparingInt(value -> value.position));
        return result;
    }
    public synchronized OccurrenceStep findOccurrenceStep(String id) {
        return occurrenceSteps.get(id);
    }
    @Override public synchronized void updateExecutionProgress(List<OccurrenceStep.ProgressChange> changes) {
        for (var change : changes)
            occurrenceSteps.put(change.stepId, change.applyTo(occurrenceSteps.get(change.stepId)));
    }
    public synchronized int nextTemplatePosition(TaskId id) {
        return templates(id).stream().mapToInt(row -> row.position).max().orElse(-1) + 1;
    }
    public synchronized int nextExecutionPosition(String id) {
        return occurrenceSteps(id).stream().mapToInt(row -> row.position).max().orElse(-1) + 1;
    }
    public synchronized void deleteOccurrenceStep(String id) {
        occurrenceSteps.remove(id);
        bookings.values().removeIf(value -> id.equals(value.occurrenceStepId));
    }
    public synchronized void updateOccurrenceStepPositions(
            List<TodayStepPositionUpdate> updates) {
        for (TodayStepPositionUpdate update : updates) {
            OccurrenceStep step = occurrenceSteps.get(update.stepId);
            if (step != null)
                occurrenceSteps.put(step.id, step.relocate(step.occurrenceId, update.position));
        }
    }
    public synchronized void compactTemplatePositions(TaskId taskId) {
        List<TaskStepTemplate> rows = templates(taskId);
        for (int index : StepPositionCompaction.changedIndices(rows, row -> row.position)) {
            TaskStepTemplate row = rows.get(index);
            updateTemplate(new TaskStepTemplate(row.id, row.taskId, index, row.text,
                    row.weekdayMask, row.intervalDays, row.prescription, row.note, row.activationKind));
        }
    }
    public synchronized void compactOccurrenceStepPositions(String occurrenceId) {
        List<OccurrenceStep> rows = occurrenceSteps(occurrenceId);
        if (rows.stream().anyMatch(row -> row.flowRunStepId != null)) return;
        List<TodayStepPositionUpdate> updates = new ArrayList<>();
        for (int index : StepPositionCompaction.changedIndices(rows, row -> row.position))
            updates.add(new TodayStepPositionUpdate(rows.get(index).id, index));
        updateOccurrenceStepPositions(updates);
    }
    public synchronized int xp() { return xp; }
    public synchronized void setXp(int value) { xp = Math.max(0, value); }
    public synchronized ComboProgress combo(String ownerId) { return combos.get(ownerId); }
    public synchronized void putCombo(ComboProgress combo) {
        combos.put(combo.ownerId, combo);
    }
    public synchronized List<ComboProgress> combosFor(List<String> owners) {
        return owners.stream().distinct().map(combos::get).filter(java.util.Objects::nonNull).toList();
    }
    public synchronized List<ComboProgress> combos() {
        return new ArrayList<>(combos.values());
    }

    @Override public synchronized void updateCombo(ComboProgress combo) {
        var previous = combos.get(combo.ownerId);
        if (previous == null || !previous.taskId.equals(combo.taskId) || previous.kind != combo.kind)
            throw new IllegalStateException("Combo account disappeared or changed");
        putCombo(combo);
    }

    @Override public synchronized void settle(RewardSettlement settlement) {
        for (var account : settlement.opened)
            if (combos.putIfAbsent(account.ownerId, account) != null)
                throw new IllegalStateException("Combo account already exists");
        settlement.updated.forEach(this::updateCombo);
        if (settlement.totalXp != null) setXp(settlement.totalXp);
        settlement.bookings.forEach(this::insertRewardBooking);
    }

    private void insertRewardBooking(RewardBooking booking) {
        if (bookings.containsKey(booking.id))
            throw new IllegalStateException("Duplicate reward booking " + booking.id);
        if (booking.reversesBookingId != null)
            for (RewardBooking value : bookings.values())
                if (booking.reversesBookingId.equals(value.reversesBookingId))
                    throw new IllegalStateException("Reward booking already reversed");
        bookings.put(booking.id, booking);
    }
    public synchronized RewardBooking findRewardBooking(String id) { return bookings.get(id); }

    /** Preserve repository order within each execution. */
    private static Map<String, List<RewardBooking>> byEffectiveOccurrence(List<RewardBooking> rows) {
        Map<String, List<RewardBooking>> result = new LinkedHashMap<>();
        for (RewardBooking row : rows)
            result.computeIfAbsent(row.effectiveOccurrenceId, ignored -> new ArrayList<>()).add(row);
        return result;
    }

    public synchronized Map<String, RewardLedger> completionLedgers(List<String> occurrenceIds) {
        Map<String, RewardLedger> result = new LinkedHashMap<>();
        byEffectiveOccurrence(rewardBookings(occurrenceIds))
                .forEach((id, rows) -> result.put(id, new ReferenceLedger(rows).completion()));
        return result;
    }

    public synchronized RewardLedger completionLedger(String occurrenceId) {
        return new ReferenceLedger(rewardBookings(occurrenceId)).completion();
    }

    public synchronized RewardLedger.HarvestBalance harvestBalance(String occurrenceId) {
        return completionLedger(occurrenceId).balance;
    }

    public synchronized Map<String, Long> historyXp(List<String> ids) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (var booking : rewardBookings(ids))
            if (booking.target == RewardBooking.Target.HEAD)
                result.merge(booking.effectiveOccurrenceId, (long) booking.xpDelta, Long::sum);
        return result;
    }

    public synchronized Map<String, RewardLedger.Display> displayRewards(List<String> occurrenceIds) {
        Map<String, RewardLedger.Display> result = new LinkedHashMap<>();
        byEffectiveOccurrence(rewardBookings(occurrenceIds))
                .forEach((id, rows) -> result.put(id, new ReferenceLedger(rows).display()));
        return result;
    }

    public synchronized Map<String, RewardLedger.StepPreview> stepPreviews(List<String> stepIds) {
        Map<String, RewardLedger.StepPreview> result = new LinkedHashMap<>();
        for (String id : stepIds) {
            OccurrenceStep step = findOccurrenceStep(id);
            if (step != null) result.put(id, new RewardLedger.StepPreview(
                    stepBalance(step), activeStepOriginal(step) != null));
        }
        return result;
    }

    public synchronized long vesselXpForFlowStep(String runId, String ownerId) {
        return vesselXpForFlowSteps(Map.of(runId, ownerId)).get(runId);
    }

    public synchronized Map<String, Long> vesselXpForFlowSteps(Map<String, String> ownersByRun) {
        Map<String, Long> totals = new LinkedHashMap<>();
        for (String id : ownersByRun.keySet()) totals.put(id, 0L);
        for (RewardBooking value : bookings.values()) {
            Occurrence occurrence = occurrences.get(value.effectiveOccurrenceId);
            if (occurrence != null && occurrence.flowRunId != null && value.target == RewardBooking.Target.VESSEL
                    && value.ownerId.equals(ownersByRun.get(occurrence.flowRunId)))
                totals.merge(occurrence.flowRunId, (long) value.xpDelta, Long::sum);
        }
        return totals;
    }

    public synchronized RewardBooking activeStepOriginal(OccurrenceStep step) {
        return new ReferenceLedger(rewardBookings(step.occurrenceId)).activeStepOriginal(step.id);
    }

    public synchronized RewardLedger.StepBalance stepBalance(OccurrenceStep step) {
        return new ReferenceLedger(rewardBookings(step.occurrenceId)).stepBalance(step.id);
    }

    public synchronized long vesselXp(String occurrenceId) {
        return rewardBookings(occurrenceId).stream().filter(row -> row.target == RewardBooking.Target.VESSEL)
                .mapToLong(row -> row.xpDelta).sum();
    }

    public synchronized boolean hasOpenSteps(String occurrenceId) {
        return !stepOrder(occurrenceId).openStepIds().isEmpty();
    }

    public synchronized String occurrenceIdForStep(String stepId) {
        var step = findOccurrenceStep(stepId);
        return step == null ? null : step.occurrenceId;
    }

    public synchronized TodayStepOrder stepOrder(String occurrenceId) {
        List<TodayStepOrder.Entry> slots = new ArrayList<>();
        for (OccurrenceStep step : occurrenceSteps(occurrenceId))
            slots.add(new TodayStepOrder.Entry(step.id, step.position, step.done));
        return new TodayStepOrder(occurrenceId, slots);
    }

    public synchronized List<RewardBooking> rewardBookings(String occurrenceId) {
        List<RewardBooking> result = new ArrayList<>();
        for (RewardBooking value : bookings.values())
            if (value.effectiveOccurrenceId.equals(occurrenceId))
                result.add(value);
        result.sort(bookingOrder());
        return result;
    }
    public synchronized List<RewardBooking> rewardBookings(
            List<String> occurrenceIds) {
        Set<String> selected = new HashSet<>(occurrenceIds);
        List<RewardBooking> result = new ArrayList<>();
        for (RewardBooking value : bookings.values())
            if (selected.contains(value.effectiveOccurrenceId))
                result.add(value);
        result.sort(bookingOrder());
        return result;
    }

    public synchronized List<ComboObligation> comboObligations() {
        return new ArrayList<>(comboObligations.values());
    }

    public synchronized Map<TaskId, LocalDate> lastPlannedOn(List<TaskId> taskIds) {
        var requested = new java.util.HashSet<>(taskIds);
        Map<TaskId, LocalDate> dates = new LinkedHashMap<>();
        for (var row : comboObligations.values())
            if (row.kind == ComboProgress.Kind.TASK && requested.contains(row.taskId))
                dates.merge(row.taskId, row.scheduledOn, java.util.function.BinaryOperator.maxBy(LocalDate::compareTo));
        return dates;
    }

    public synchronized List<ComboObligation> firstOpenObligations(LocalDate before) {
        var open = openComboObligations();
        Map<String, LocalDate> earliest = new LinkedHashMap<>();
        for (var row : open)
            earliest.merge(row.ownerId, row.scheduledOn, java.util.function.BinaryOperator.minBy(LocalDate::compareTo));
        return open.stream().filter(row -> row.scheduledOn.isBefore(before)
                && row.scheduledOn.equals(earliest.get(row.ownerId))).toList();
    }

    public synchronized Map<String, List<LocalDate>> openObligationDates(LocalDate through) {
        Map<String, List<LocalDate>> dates = new LinkedHashMap<>();
        for (var row : openComboObligations())
            if (!row.scheduledOn.isAfter(through))
                dates.computeIfAbsent(row.ownerId, ignored -> new ArrayList<>()).add(row.scheduledOn);
        dates.replaceAll((owner, days) -> days.stream().distinct().sorted().toList());
        return dates;
    }

    public synchronized List<ComboObligation> openComboObligations() {
        return comboObligations.values().stream()
                .filter(value -> value.state == ComboObligation.State.OPEN).toList();
    }

    public synchronized List<ComboObligation> openComboObligations(String ownerId, TaskSlot slot) {
        return openComboObligations().stream()
                .filter(value -> value.ownerId.equals(ownerId) && value.slot == slot).toList();
    }

    public synchronized Map<String, Occurrence> scheduledOrigins(List<String> ids) {
        Map<String, Occurrence> origins = new LinkedHashMap<>();
        for (String id : ids) {
            var seen = new HashSet<String>();
            Occurrence start = occurrences.get(id);
            Occurrence row = start;
            while (row != null && seen.add(row.id) && row.taskId.equals(start.taskId)
                    && row.scheduledOn.equals(start.scheduledOn)) {
                if (row.carriedFromId() == null) {
                    origins.put(id, row);
                    break;
                }
                row = occurrences.get(row.carriedFromId());
            }
        }
        return origins;
    }

    public synchronized void resolveAssignedObligations(List<String> owners, String occurrenceId,
                                                        TaskSlot collapseSlot, LocalDate day) {
        comboObligations.replaceAll((id, row) -> owners.contains(row.ownerId)
                && (row.occurrenceId.equals(occurrenceId) || row.slot == collapseSlot)
                ? row.resolve(day) : row);
    }

    public synchronized void reopenObligations(String ownerId, String occurrenceId, LocalDate day) {
        for (var row : resolvedComboObligations(ownerId, occurrenceId, day))
            comboObligations.put(row.id, row.reopen());
    }

    public synchronized List<ComboObligation> resolvedComboObligations(String ownerId, String occurrenceId,
                                                                     LocalDate resolvedOn) {
        return comboObligations.values().stream().filter(value -> value.state == ComboObligation.State.RESOLVED
                && value.ownerId.equals(ownerId) && value.occurrenceId.equals(occurrenceId)
                && resolvedOn.equals(value.resolvedOn)).toList();
    }

    public synchronized void insertComboObligations(List<ComboObligation> values) {
        for (ComboObligation value : values) comboObligations.putIfAbsent(value.id, value);
    }

    public synchronized List<ComboDecayPeriod> pendingDecayPeriods(List<ComboDecayPeriod> candidates) {
        List<ComboDecayPeriod> result = new ArrayList<>();
        for (ComboDecayPeriod period : candidates) {
            for (LocalDate day = period.first; ; day = day.plusDays(1)) {
                if (!comboDecayEvents.containsKey(decayKey(period.ownerId, day)))
                    result.add(new ComboDecayPeriod(period.ownerId, day, day));
                if (day.equals(period.last)) break;
            }
        }
        return result;
    }

    public synchronized ComboDecayEvent comboDecayEvent(String ownerId,
                                                                   LocalDate eventOn) {
        return comboDecayEvents.get(decayKey(ownerId, eventOn));
    }

    public synchronized void recordDecay(String ownerId, LocalDate eventOn, RewardBooking deduction) {
        ComboDecayEvent event = ComboDecayEvent.evaluated(ownerId, eventOn, deduction);
        if (deduction != null) insertRewardBooking(deduction);
        String key = decayKey(event.ownerId, event.eventOn);
        if (comboDecayEvents.putIfAbsent(key, event) != null)
            throw new IllegalStateException("Duplicate combo decay event " + key);
    }























    private List<Occurrence> byState(OccurrenceState state) {
        List<Occurrence> result = new ArrayList<>();
        for (Occurrence value : occurrences.values()) if (value.state == state) result.add(value);
        return result;
    }

    private static Comparator<RewardBooking> bookingOrder() {
        return Comparator.comparing((RewardBooking value) -> value.bookedOn)
                .thenComparing(value -> value.id);
    }

    private static Comparator<TaskScheduleEntry> scheduleOrder() {
        return Comparator.comparingInt((TaskScheduleEntry value) -> value.slot.rank)
                .thenComparingLong(value -> value.displayOrder).thenComparing(value -> value.id);
    }

    private Snapshot snapshot() {
        return new Snapshot(new LinkedHashMap<>(tasks), new LinkedHashMap<>(templates),
                new LinkedHashMap<>(schedule), new LinkedHashMap<>(occurrences),
                new LinkedHashMap<>(occurrenceSteps),
                new LinkedHashMap<>(combos), new LinkedHashMap<>(bookings),
                new LinkedHashMap<>(comboObligations),
                new LinkedHashMap<>(comboDecayEvents),
                xp);
    }

    private void restore(Snapshot value) {
        tasks = value.tasks;
        templates = value.templates;
        schedule = value.schedule;
        occurrences = value.occurrences;
        occurrenceSteps = value.occurrenceSteps;
        combos = value.combos;
        bookings = value.bookings;
        comboObligations = value.comboObligations;
        comboDecayEvents = value.comboDecayEvents;
        xp = value.xp;
    }

    private static final class Snapshot {
        final Map<TaskId, Task> tasks;
        final Map<String, TaskStepTemplate> templates;
        final Map<String, TaskScheduleEntry> schedule;
        final Map<String, Occurrence> occurrences;
        final Map<String, OccurrenceStep> occurrenceSteps;
        final Map<String, ComboProgress> combos;
        final Map<String, RewardBooking> bookings;
        final Map<String, ComboObligation> comboObligations;
        final Map<String, ComboDecayEvent> comboDecayEvents;
        final int xp;

        Snapshot(Map<TaskId, Task> tasks, Map<String, TaskStepTemplate> templates,
                 Map<String, TaskScheduleEntry> schedule,
                 Map<String, Occurrence> occurrences,
                 Map<String, OccurrenceStep> occurrenceSteps,
                 Map<String, ComboProgress> combos, Map<String, RewardBooking> bookings,
                 Map<String, ComboObligation> comboObligations,
                 Map<String, ComboDecayEvent> comboDecayEvents,
                 int xp) {
            this.tasks = tasks;
            this.templates = templates;
            this.schedule = schedule;
            this.occurrences = occurrences;
            this.occurrenceSteps = occurrenceSteps;
            this.combos = combos;
            this.bookings = bookings;
            this.comboObligations = comboObligations;
            this.comboDecayEvents = comboDecayEvents;
            this.xp = xp;
        }
    }

    private static String decayKey(String ownerId, LocalDate eventOn) {
        return ownerId + '|' + eventOn;
    }
}
