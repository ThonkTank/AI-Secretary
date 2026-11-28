package de.thonktank.autosecretary;

public enum NavigationDestination {
    TODAY,
    ALL_TASKS,
    ASSISTANT,
    OPTIONS,
    MANAGEMENT;

    public boolean isTaskList() { return this == TODAY || this == ALL_TASKS; }
}
