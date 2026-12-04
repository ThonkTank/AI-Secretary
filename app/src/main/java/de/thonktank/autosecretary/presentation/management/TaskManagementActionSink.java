package de.thonktank.autosecretary.presentation.management;

/** Java-compatible input boundary for the Compose management screen. */
@FunctionalInterface
public interface TaskManagementActionSink {
    void emit(TaskManagementAction action);
}
