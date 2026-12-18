package de.thonktank.autosecretary;

/** Preserve raw input, including whitespace, without cutting a supplementary character in half. */
public final class Utf16 {
    private Utf16() {}

    public static String prefix(String text, int limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative text limit");
        if (text.length() <= limit) return text;
        int end = limit;
        if (end > 0 && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) end--;
        return text.substring(0, end);
    }
}
