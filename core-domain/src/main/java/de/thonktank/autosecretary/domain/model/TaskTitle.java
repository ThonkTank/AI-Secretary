package de.thonktank.autosecretary.domain.model;

/** Task and flow titles share the same persisted limit in UTF-16 code units. */
public final class TaskTitle {
    public static final int MAX_LENGTH = 120;

    private TaskTitle() {}

    public static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    public static boolean isValid(String value) {
        return validLength(normalize(value).length());
    }

    private static boolean validLength(int length) {
        return length > 0 && length <= MAX_LENGTH;
    }

    public static String requireValid(String value) {
        String title = normalize(value);
        if (!validLength(title.length()))
            throw new IllegalArgumentException("Task title must contain 1 to " + MAX_LENGTH + " characters");
        return title;
    }
}
