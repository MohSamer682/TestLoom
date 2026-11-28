package io.testloom.core.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkerTest {

    @Test
    void keepsShortTextWhole() {
        assertEquals(List.of("one short section"), Chunker.split("one short section", 100));
    }

    @Test
    void neverExceedsTheLimitAndLosesNothing() {
        String text = ("## 3.1 Leave requests\n" + "An employee can submit a request. ".repeat(40) + "\n\n").repeat(6);
        List<String> chunks = Chunker.split(text, 900);
        assertTrue(chunks.size() > 1, "expected several chunks");
        chunks.forEach(c -> assertTrue(c.length() <= 900, "chunk of " + c.length()));
        assertEquals(text.replaceAll("\\s+", ""), String.join("", chunks).replaceAll("\\s+", ""));
    }

    @Test
    void prefersToBreakBeforeAHeading() {
        String text = "# A\n" + "x".repeat(50) + "\n# B\n" + "y".repeat(50);
        List<String> chunks = Chunker.split(text, 70);
        assertTrue(chunks.get(1).startsWith("# B"), "second chunk starts with: " + chunks.get(1));
    }

    @Test
    void cutsAnUnbrokenRunAtTheLimit() {
        List<String> chunks = Chunker.split("z".repeat(250), 100);
        assertEquals(3, chunks.size());
    }
}
