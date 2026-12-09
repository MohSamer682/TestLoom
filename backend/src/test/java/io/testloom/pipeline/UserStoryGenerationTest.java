package io.testloom.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.testloom.support.PipelineTest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A realistic user story run through the whole pipeline with the replies a capable model gives, including the two
 * mistakes models make most: skipping the story's acceptance criteria and tracing a test to a requirement it does not test.
 */
class UserStoryGenerationTest extends PipelineTest {

    private static String story(String file) throws IOException {
        try (InputStream in = UserStoryGenerationTest.class.getResourceAsStream("/stories/password-reset/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void testsCoverEveryAcceptanceCriterionAndTraceOnlyWhatTheyTest() throws Exception {
        postJson(session, "/api/projects/" + project + "/documents/text",
            Map.of("title", "US-14.md", "kind", "USER_STORIES", "text", story("story.md")));
        llm.reply(story("1-analysis.json"));
        assertEquals("SUCCEEDED", run("ANALYSE", Map.of()).get("status").asText());
        assertTrue(llm.prompts().get(0).contains("(USER_STORIES)"), "the model is told the document holds user stories");
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session)).andExpect(status().isNoContent());

        llm.reply(story("2-design-misses-acceptance-criteria.json"), story("3-design.json"),
            story("4-write-overtraces.json"), story("5-write.json"), story("6-write.json"));
        JsonNode run = run("GENERATE_TESTS", Map.of());
        assertEquals("SUCCEEDED", run.get("status").asText(), run.toString());
        assertEquals("7 test conditions with 16 coverage items", run.get("stages").get(0).get("detail").asText());
        assertEquals("12 test cases written", run.get("stages").get(1).get("detail").asText());
        assertEquals("No gaps: every coverage item has a test", run.get("stages").get(2).get("detail").asText());

        var prompts = llm.prompts();
        String design = prompts.get(1);
        assertTrue(design.contains("Feature: US-14 Reset a forgotten password"), "design sees the story: " + design);
        assertTrue(design.contains("acceptance criterion: AC1") || design.contains("acceptance criterion: Given I enter the email of my account"), design);
        String designRepair = prompts.get(2);
        assertTrue(designRepair.contains("REQ-003 has 1 acceptance criterion but no ACCEPTANCE_CRITERIA condition"), designRepair);
        assertTrue(designRepair.contains("REQ-004 has 1 acceptance criterion but no ACCEPTANCE_CRITERIA condition"), designRepair);
        assertFalse(designRepair.contains("REQ-001 has"), designRepair);
        String write = prompts.get(3);
        assertTrue(write.contains("Feature: US-14 Reset a forgotten password"), "write sees the story: " + write);
        assertTrue(write.contains("Acceptance criteria: The new password must be 8 to 64 characters long"), write);
        String writeRepair = prompts.get(4);
        assertTrue(writeRepair.contains("lists REQ-001 but covers none of its coverage items"), writeRepair);

        // Every acceptance criterion of every requirement has its own coverage item, and each is covered.
        Map<String, Integer> criteria = new HashMap<>();
        get("/requirements").forEach(r -> criteria.put(r.get("code").asText(), r.get("acceptanceCriteria").size()));
        Map<String, Integer> criterionItems = new HashMap<>();
        for (JsonNode c : get("/conditions")) {
            for (JsonNode item : c.get("coverageItems")) {
                assertTrue(item.get("covered").asBoolean(), item.toString());
                if ("ACCEPTANCE_CRITERION".equals(item.get("kind").asText())) {
                    criterionItems.merge(c.get("requirementCode").asText(), 1, Integer::sum);
                }
            }
        }
        assertEquals(criteria, criterionItems);

        // A test case traces only to the requirements whose coverage items it covers.
        Map<String, String> itemOwner = new HashMap<>();
        get("/conditions").forEach(c -> c.get("coverageItems").forEach(i -> itemOwner.put(i.get("code").asText(), c.get("requirementCode").asText())));
        for (JsonNode t : get("/test-cases")) {
            Set<String> owners = new HashSet<>();
            t.get("coverageItemCodes").forEach(code -> owners.add(itemOwner.get(code.asText())));
            Set<String> traced = new HashSet<>();
            t.get("requirementCodes").forEach(code -> traced.add(code.asText()));
            assertEquals(owners, traced, t.get("code").asText());
            t.get("steps").forEach(s -> assertFalse(s.get("expectedResult").asText().isBlank(), t.toString()));
        }

        JsonNode coverage = get("/coverage");
        assertEquals(4, coverage.get("requirements").get("covered").asInt());
        assertEquals(16, coverage.get("items").get("covered").asInt());
        assertEquals(16, coverage.get("items").get("total").asInt());
        var suites = get("/suites");
        assertTrue(suites.findValuesAsText("name").contains("US-14 Reset a forgotten password (acceptance)"), suites.toString());
    }
}
