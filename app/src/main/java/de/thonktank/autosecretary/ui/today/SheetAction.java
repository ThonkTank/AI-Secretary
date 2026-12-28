package de.thonktank.autosecretary.ui.today;

/** A labelled action shared by gestures, menus and accessibility controls. */
public record SheetAction(int label, Runnable perform) {}
