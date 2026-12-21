package de.thonktank.autosecretary;

import android.os.Bundle;

/** Immutable wizard navigation state. */
public final class TaskEditorNavigation {
    public final EditorUiState.Page page;
    public final boolean returnToSummary;
    public final String expandedStepId;
    public final boolean addingSteps;

    public TaskEditorNavigation(EditorUiState.Page page, boolean returnToSummary,
                                String expandedStepId) {
        this(page, returnToSummary, expandedStepId, false);
    }

    TaskEditorNavigation(EditorUiState.Page page, boolean returnToSummary,
                         String expandedStepId, boolean addingSteps) {
        this.page = page == null ? EditorUiState.Page.TITLE : page;
        this.returnToSummary = returnToSummary;
        this.expandedStepId = expandedStepId;
        this.addingSteps = addingSteps && expandedStepId != null;
    }

    public TaskEditorNavigation withPage(EditorUiState.Page value, boolean returnValue) {
        return new TaskEditorNavigation(value, returnValue, expandedStepId, addingSteps);
    }

    public TaskEditorNavigation withExpandedStep(String id) {
        return new TaskEditorNavigation(page, returnToSummary, id, addingSteps && expandedStepId.equals(id));
    }

    Bundle toBundle() {
        Bundle bundle = new Bundle();
        bundle.putString("page", page.name());
        bundle.putBoolean("return_summary", returnToSummary);
        bundle.putString("expanded", expandedStepId);
        bundle.putBoolean("adding_steps", addingSteps);
        return bundle;
    }

    static TaskEditorNavigation fromBundle(Bundle bundle, EditorUiState.Page fallback) {
        if (bundle == null) return new TaskEditorNavigation(fallback, false, null);
        return new TaskEditorNavigation(restorePage(bundle.getString("page"), fallback),
                bundle.getBoolean("return_summary"),
                bundle.getString("expanded"), bundle.getBoolean("adding_steps"));
    }

    static EditorUiState.Page restorePage(String name, EditorUiState.Page fallback) {
        return "FLOW".equals(name) ? EditorUiState.Page.STEPS
                : BundleValues.enumValue(EditorUiState.Page.class, name, fallback);
    }
}
