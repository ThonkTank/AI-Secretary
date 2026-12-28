package de.thonktank.autosecretary.ui.today;

/** A labelled action shared by gestures, menus and accessibility controls. */
public final class SheetAction {
    private final int label;
    private final Runnable perform;

    SheetAction(int label, Runnable perform) {
        this.label = label;
        this.perform = perform;
    }

    public int label() { return label; }
    public Runnable perform() { return perform; }
}
