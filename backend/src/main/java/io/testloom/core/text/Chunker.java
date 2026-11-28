package io.testloom.core.text;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a long document into pieces that each fit one model call.
 * Breaks before a heading where it can, otherwise at a blank line, then a line end, then a space.
 */
public final class Chunker {

    private Chunker() {
    }

    public static List<String> split(String text, int maxChars) {
        if (maxChars < 1) {
            throw new IllegalArgumentException("maxChars must be positive");
        }
        List<String> chunks = new ArrayList<>();
        String rest = text.strip();
        while (rest.length() > maxChars) {
            int cut = breakPoint(rest, maxChars);
            String piece = rest.substring(0, cut).strip();
            if (!piece.isEmpty()) {
                chunks.add(piece);
            }
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            chunks.add(rest);
        }
        return chunks;
    }

    private static int breakPoint(String text, int max) {
        String window = text.substring(0, max + 1);
        int floor = max / 3; // never make a piece smaller than a third of the limit
        int heading = window.lastIndexOf("\n#");
        if (heading > floor) {
            return heading + 1;
        }
        for (String separator : new String[] {"\n\n", "\n", " "}) {
            int at = window.lastIndexOf(separator);
            if (at > floor) {
                return at + separator.length();
            }
        }
        return max;
    }
}
