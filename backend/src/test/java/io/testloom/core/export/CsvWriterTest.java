package io.testloom.core.export;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void quotesCommasQuotesAndLineBreaks() {
        assertEquals("TC-001,\"Pay \"\"overtime\"\", weekends\",\"line1\nline2\"",
            CsvWriter.row(List.of("TC-001", "Pay \"overtime\", weekends", "line1\nline2")));
    }

    @Test
    void stopsASpreadsheetFromRunningACellAsAFormula() {
        assertEquals("'=SUM(A1:A9)", CsvWriter.safe("=SUM(A1:A9)"));
        assertEquals("'+1", CsvWriter.safe("+1"));
        assertEquals("'-2", CsvWriter.safe("-2"));
        assertEquals("'@cmd", CsvWriter.safe("@cmd"));
        assertEquals("plain", CsvWriter.safe("plain"));
    }

    @Test
    void treatsMissingValuesAsEmpty() {
        assertEquals("a,,b", CsvWriter.row(java.util.Arrays.asList("a", null, "b")));
    }
}
