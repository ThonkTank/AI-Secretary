package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

public final class Dashboard {
    public final List<TodayPlacement> todayPlacements;
    public final java.util.Set<String> hiddenToday;
    public final List<de.thonktank.autosecretary.domain.today.TaskResumption> resumptions;
    public final int xp;
    public final List<DashboardTask> tasks;
    public final List<DashboardTask> additionalExecutions;
    /** Accounts referenced by this projection, including transferred steps and frozen runs. */
    public final Map<String, ComboProgress> combos;
    public final List<FlowRunSummary> flowRuns;
    public final List<FlowTaskSheet> flowTaskSheets;

    public Dashboard(int xp, List<DashboardTask> tasks) {
        this(xp, tasks, Collections.emptyMap());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos) {
        this(xp, tasks, combos, Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns) {
        this(xp, tasks, combos, flowRuns, Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets) {
        this(xp, tasks, combos, flowRuns, flowTaskSheets, Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements) {
        this(xp, tasks, combos, flowRuns, flowTaskSheets, placements, Collections.emptySet());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements, java.util.Set<String> hiddenToday) {
        this(xp, tasks, combos, flowRuns, flowTaskSheets, placements, hiddenToday, Collections.emptyList(), Collections.emptyList());
    }

    public Dashboard(int xp, List<DashboardTask> tasks, Map<String, ComboProgress> combos,
                     List<FlowRunSummary> flowRuns, List<FlowTaskSheet> flowTaskSheets,
                     List<TodayPlacement> placements, java.util.Set<String> hiddenToday,
                     List<DashboardTask> additionalExecutions,
                     List<de.thonktank.autosecretary.domain.today.TaskResumption> resumptions) {
        this.resumptions = Collections.unmodifiableList(new ArrayList<>(resumptions));
        this.additionalExecutions = Collections.unmodifiableList(new ArrayList<>(additionalExecutions));
        this.hiddenToday = Collections.unmodifiableSet(new java.util.HashSet<>(hiddenToday));
        this.todayPlacements = Collections.unmodifiableList(new ArrayList<>(placements));
        this.xp = Math.max(0, xp);
        this.tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
        this.combos = Collections.unmodifiableMap(new LinkedHashMap<>(combos));
        this.flowRuns = Collections.unmodifiableList(new ArrayList<>(flowRuns));
        this.flowTaskSheets = Collections.unmodifiableList(new ArrayList<>(flowTaskSheets));
    }
}
