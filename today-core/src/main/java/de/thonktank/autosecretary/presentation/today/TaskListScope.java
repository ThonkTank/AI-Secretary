package de.thonktank.autosecretary.presentation.today;

/** Both scopes share one explicit order override, but have different defaults. */
public enum TaskListScope {
    TODAY, ALL;

    public boolean priorityFor(Boolean override) {
        return override == null ? this == ALL : override;
    }
}
