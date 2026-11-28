package io.testloom.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.support.FakeLlm;
import java.util.List;
import org.junit.jupiter.api.Test;

class StructuredCallerTest {

    record Answer(String value) {
    }

    private static List<String> check(Answer a) {
        return a.value() == null ? List.of("value is required.") : List.of();
    }

    @Test
    void readsFencedJson() {
        var llm = new FakeLlm().reply("Here you go:\n```json\n{\"value\":\"ok\"}\n```");
        assertEquals("ok", StructuredCaller.call(llm, "sys", "user", 100, Answer.class, StructuredCallerTest::check).value());
    }

    @Test
    void repairsOnceWithTheErrors() {
        var llm = new FakeLlm().reply("{\"value\": ", "{\"other\":1}", "{\"value\":\"fixed\"}");
        assertThrows(StageException.class, () -> StructuredCaller.call(llm, "sys", "user", 100, Answer.class, StructuredCallerTest::check));
        var llm2 = new FakeLlm().reply("{\"other\":1}", "{\"value\":\"fixed\"}");
        assertEquals("fixed", StructuredCaller.call(llm2, "sys", "user", 100, Answer.class, StructuredCallerTest::check).value());
        assertTrue(llm2.prompts().get(1).contains("- value is required."));
    }

    @Test
    void givesUpAfterTwoBadReplies() {
        var llm = new FakeLlm().reply("no json here", "still none");
        var e = assertThrows(StageException.class, () -> StructuredCaller.call(llm, "sys", "user", 100, Answer.class, StructuredCallerTest::check));
        assertTrue(e.getMessage().startsWith("The model's reply failed validation twice"), e.getMessage());
    }
}
