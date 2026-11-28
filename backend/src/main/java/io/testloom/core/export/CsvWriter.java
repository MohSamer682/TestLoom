package io.testloom.core.export;

import java.util.List;
import java.util.stream.Collectors;

/** RFC 4180 CSV with protection against spreadsheet formula injection. */
public final class CsvWriter {

    private CsvWriter() {
    }

    public static String row(List<String> cells) {
        return cells.stream().map(CsvWriter::cell).collect(Collectors.joining(","));
    }

    /** Prefixes a value that a spreadsheet would run as a formula, so it shows as text. */
    public static String safe(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    private static String cell(String value) {
        String text = safe(value);
        boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
        return quote ? '"' + text.replace("\"", "\"\"") + '"' : text;
    }
}
