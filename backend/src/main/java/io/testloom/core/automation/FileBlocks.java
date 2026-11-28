package io.testloom.core.automation;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads "=== FILE: path ===" blocks from a model reply, refusing any path outside the allowed folders. */
public final class FileBlocks {

    private static final Pattern HEADER = Pattern.compile("(?m)^=== FILE: (.+?) ===\\s*$");
    private static final Pattern FENCE = Pattern.compile("(?s)^\\s*```[\\w+-]*\\n(.*?)\\n?```\\s*$");

    private FileBlocks() {
    }

    public static Map<String, String> parse(String reply, Set<String> allowedRoots) {
        Map<String, String> files = new LinkedHashMap<>();
        Matcher m = HEADER.matcher(reply);
        String path = null;
        int bodyStart = 0;
        while (m.find()) {
            if (path != null) {
                files.put(path, body(reply.substring(bodyStart, m.start())));
            }
            path = checked(m.group(1).trim(), allowedRoots);
            bodyStart = m.end();
        }
        if (path == null) {
            throw new IllegalArgumentException("The model's reply contains no file blocks.");
        }
        files.put(path, body(reply.substring(bodyStart)));
        return files;
    }

    private static String checked(String path, Set<String> allowedRoots) {
        String normal = Path.of(path).normalize().toString().replace('\\', '/');
        boolean inside = !path.contains("..") && !path.startsWith("/") && normal.equals(path)
            && allowedRoots.stream().anyMatch(path::startsWith);
        if (!inside) {
            throw new IllegalArgumentException("The model tried to write outside the allowed folders: " + path);
        }
        return path;
    }

    private static String body(String raw) {
        String text = raw.startsWith("\n") ? raw.substring(1) : raw;
        Matcher fence = FENCE.matcher(text);
        if (fence.matches()) {
            text = fence.group(1) + "\n";
        }
        text = text.stripTrailing();
        return text.isEmpty() ? "" : text + "\n";
    }
}
