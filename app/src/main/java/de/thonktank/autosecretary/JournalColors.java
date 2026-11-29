package de.thonktank.autosecretary;

import android.graphics.Color;

/** Ink and paper shared by the journal's day and night pages. */
public final class JournalColors {
    public static final int CANOPY = 0xff223e35;
    public static final int CREAM = 0xfffdf4e2;
    public static final int LICHEN = 0xffd3dec9;

    public static boolean night(DayPalette palette) { return Color.luminance(palette.leaf1) < .25; }
    public static int paper(DayPalette palette) { return night(palette) ? 0xff343b2f : 0xfffbefd7; }
    public static int edge(DayPalette palette) { return night(palette) ? 0xff61634d : 0xffd8c7a8; }
    public static int wood(DayPalette palette) { return night(palette) ? 0xffddb980 : 0xffa66f36; }

    public static int sheetEdge(DayPalette palette) { return night(palette) ? 0xff515442 : 0xffcabe9b; }
    public static int moss(DayPalette palette) { return night(palette) ? 0xffb8c697 : 0xff345443; }

    private JournalColors() {}
}
