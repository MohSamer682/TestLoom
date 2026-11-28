package io.testloom.core.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class JsonExtractorTest {

    @Test
    void takesJsonOutOfAMarkdownFence() {
        String reply = "Here you go:\n```json\n{\"requirements\": [1, 2]}\n```\nAnything else?";
        assertEquals("{\"requirements\": [1, 2]}", JsonExtractor.extract(reply));
    }

    @Test
    void ignoresBracesInsideStrings() {
        String reply = "{\"note\": \"use } and { freely\", \"n\": {\"x\": 1}} trailing words";
        assertEquals("{\"note\": \"use } and { freely\", \"n\": {\"x\": 1}}", JsonExtractor.extract(reply));
    }

    @Test
    void handlesEscapedQuotes() {
        String reply = "{\"q\": \"she said \\\"hi}\\\"\"}";
        assertEquals(reply, JsonExtractor.extract(reply));
    }

    @Test
    void acceptsATopLevelArray() {
        assertEquals("[{\"a\":1}]", JsonExtractor.extract("result: [{\"a\":1}]"));
    }

    @Test
    void refusesProseWithoutJson() {
        var error = assertThrows(IllegalArgumentException.class, () -> JsonExtractor.extract("I cannot help with that."));
        assertEquals("The model's reply contains no JSON.", error.getMessage());
    }

    @Test
    void refusesJsonThatNeverCloses() {
        var error = assertThrows(IllegalArgumentException.class, () -> JsonExtractor.extract("{\"a\": [1, 2"));
        assertEquals("The model's reply was cut off before the JSON ended.", error.getMessage());
    }
}
