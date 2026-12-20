package de.thonktank.autosecretary;

public enum NavigationDestination {
    TASK_LIST,
    ASSISTANT,
    OPTIONS,
    MANAGEMENT;

    public boolean isTaskList() { return this == TASK_LIST; }
}
