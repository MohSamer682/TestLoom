package io.testloom.core.text;

/** Null-safe string checks shared by the validators and the code that saves model replies. */
public final class Text {

    private Text() {
    }

    public static boolean missing(String s) {
        return s == null || s.isBlank();
    }

    /** The trimmed text, or "" for null. */
    public static String clean(String s) {
        return s == null ? "" : s.trim();
    }
}
