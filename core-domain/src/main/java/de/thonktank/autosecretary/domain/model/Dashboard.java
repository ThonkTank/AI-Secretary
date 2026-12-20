package de.thonktank.autosecretary.domain.model;

import de.thonktank.autosecretary.domain.today.TaskResumption;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Dashboard {
    public final List<TodayPlacement> todayPlacements;
    public final Set<String> hiddenToday;
    public final List<TaskResumption> resumptions;
    public final int xp;
    public final List<DashboardTask> tasks;
    public final List<DashboardRow.History> history;
    public final List<DashboardTask> additionalExecutions;
    /** Accounts referenced by this projection, including transferred steps and frozen runs. */
    public final Map<String, ComboProgress> combos;
    public final List<FlowRunSummary> flowRuns;
    public final List<FlowTaskSheet> flowTaskSheets;

    public Dashboard(int xp, List<DashboardTask> tasks) {
        this(xp, tasks, Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements) {
        this(xp, tasks, combos, flowRuns, flowTaskSheets, placements, Collections.emptySet());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements, Set<String> hiddenToday) {
        this(xp, tasks, combos, flowRuns, flowTaskSheets, placements, hiddenToday,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements, Set<String> hiddenToday,
                     List<DashboardTask> additionalExecutions, List<TaskResumption> resumptions,
                     List<DashboardRow.History> history) {
        this.history = Collections.unmodifiableList(new ArrayList<>(history));
        this.resumptions = Collections.unmodifiableList(new ArrayList<>(resumptions));
        this.additionalExecutions = Collections.unmodifiableList(new ArrayList<>(additionalExecutions));
        this.hiddenToday = Collections.unmodifiableSet(new HashSet<>(hiddenToday));
        this.todayPlacements = Collections.unmodifiableList(new ArrayList<>(placements));
        this.xp = Math.max(0, xp);
        this.tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
        this.combos = Collections.unmodifiableMap(new LinkedHashMap<>(combos));
        this.flowRuns = Collections.unmodifiableList(new ArrayList<>(flowRuns));
        this.flowTaskSheets = Collections.unmodifiableList(new ArrayList<>(flowTaskSheets));
    }
}
