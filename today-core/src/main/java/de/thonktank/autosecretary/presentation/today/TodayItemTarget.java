package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.model.TodayPlacement.Kind;

/** Closed identity for a focusable Today card. */
public final class TodayItemTarget {
    public final Kind kind;
    public final String id;
    private final String key;

    TodayItemTarget(Kind kind, String id) {
        if (kind == null || id == null || id.trim().isEmpty())
            throw new IllegalArgumentException("Today item target is required");
        this.kind = kind;
        this.id = id;
        this.key = TodayPlacement.key(kind, id);
    }

    public boolean isOccurrence() { return kind == Kind.OCCURRENCE; }
    public boolean isFlowTaskSheet() { return kind == Kind.FLOW_TASK_SHEET; }
    public boolean isTask() { return kind == Kind.TASK; }
    public String key() { return key; }

    public static TodayItemTarget occurrence(String id) {
        return new TodayItemTarget(Kind.OCCURRENCE, id);
    }

    public static TodayItemTarget flowTaskSheet(String id) {
        return new TodayItemTarget(Kind.FLOW_TASK_SHEET, id);
    }

    public static TodayItemTarget task(String id) {
        return new TodayItemTarget(Kind.TASK, id);
    }
}
