package io.testloom.common;

/** Rules for PATCH bodies, where a field that is not sent keeps its current value. */
public final class PatchFields {

    private PatchFields() {
    }

    /** The trimmed new text, or the current text when none was sent. A required field may not be emptied. */
    public static String text(String value, String current, String emptyMessage) {
        if (value == null) {
            return current;
        }
        if (value.isBlank()) {
            throw new BadRequestException(emptyMessage);
        }
        return value.trim();
    }

    /** Optional text: the trimmed new value, or the current one when none was sent. */
    public static String optional(String value, String current) {
        return value == null ? current : value.trim();
    }
}
