package io.testloom.core.json;

/** Pulls the first complete JSON object or array out of a model reply that may include prose or code fences. */
public final class JsonExtractor {

    private JsonExtractor() {
    }

    public static String extract(String reply) {
        int start = -1;
        for (int i = 0; i < reply.length(); i++) {
            char c = reply.charAt(i);
            if (c == '{' || c == '[') {
                start = i;
                break;
            }
        }
        if (start < 0) {
            throw new IllegalArgumentException("The model's reply contains no JSON.");
        }
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < reply.length(); i++) {
            char c = reply.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            switch (c) {
                case '"' -> inString = true;
                case '{', '[' -> depth++;
                case '}', ']' -> {
                    depth--;
                    if (depth == 0) {
                        return reply.substring(start, i + 1);
                    }
                }
                default -> { }
            }
        }
        throw new IllegalArgumentException("The model's reply was cut off before the JSON ended.");
    }
}
