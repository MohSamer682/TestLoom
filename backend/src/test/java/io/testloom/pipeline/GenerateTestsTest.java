package io.testloom.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.PipelineTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class GenerateTestsTest extends PipelineTest {

    public static final String ANALYSIS = """
        {"requirements":[{"ref":"R1","title":"Leave days per request","statement":"A request is for 1 to 20 working days.","type":"BUSINESS_RULE",
          "feature":"Submit leave","likelihood":"HIGH","impact":"HIGH","priorityRationale":"Range rule; pay depends on it.","sourceRef":"3.2",
          "acceptanceCriteria":[]}],"findings":[]}""";

    static final String DESIGN_BAD = """
        {"conditions":[{"requirementCode":"REQ-001","description":"Days requested","technique":"EQUIVALENCE_PARTITIONING","rationale":"Range",
          "coverageItems":[{"kind":"VALID_PARTITION","description":"1-20","testData":"5","expected":"Accepted"},
                           {"kind":"BOUNDARY_VALUE","description":"0","testData":"0","expected":"Refused"}]}]}""";

    public static final String DESIGN = """
        {"conditions":[{"requirementCode":"REQ-001","description":"Days requested","technique":"EQUIVALENCE_PARTITIONING","rationale":"Range",
          "coverageItems":[{"kind":"VALID_PARTITION","description":"1 to 20 days","testData":"5","expected":"Request saved"},
                           {"kind":"INVALID_PARTITION","description":"Below 1","testData":"0","expected":"Error: at least 1 day"},
                           {"kind":"INVALID_PARTITION","description":"Above 20","testData":"21","expected":"Error: at most 20 days"}]}]}""";

    public static String testCase(String title, String polarity, String items) {
        return """
            {"title":"%s","objective":"Check the day range","preconditions":"Signed in as an employee","postconditions":"No request saved",
             "steps":[{"action":"Enter the days and submit","testData":"see items","expectedResult":"The message in the items is shown"}],
             "polarity":"%s","technique":"EQUIVALENCE_PARTITIONING","requirementCodes":["REQ-001"],"coverageItemCodes":[%s],
             "automation":{"executionFrequency":"HIGH","featureStability":"HIGH","needsHumanJudgement":false,"repeatsWithManyDataSets":true}}"""
            .formatted(title, polarity, items);
    }

    @BeforeEach
    void approvedRequirement() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(ANALYSIS);
        assertEquals("SUCCEEDED", run("ANALYSE", Map.of()).get("status").asText());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session)).andExpect(status().isNoContent());
    }

    @Test
    void designsWritesAndFillsTheGap() throws Exception {
        llm.reply(DESIGN_BAD, DESIGN,
            "{\"testCases\":[" + testCase("Valid days", "POSITIVE", "\"CI-001\"") + "," + testCase("Too few days", "NEGATIVE", "\"CI-002\"") + "]}",
            "{\"testCases\":[" + testCase("Too many days", "NEGATIVE", "\"CI-003\"") + "]}");
        var run = run("GENERATE_TESTS", Map.of());
        assertEquals("SUCCEEDED", run.get("status").asText(), run.toString());
        assertEquals("1 test conditions with 3 coverage items", run.get("stages").get(0).get("detail").asText());
        assertEquals("2 test cases written; 1 coverage items left for gap-fill", run.get("stages").get(1).get("detail").asText());
        assertEquals("1 test cases fill 1 of 1 gaps", run.get("stages").get(2).get("detail").asText());

        assertTrue(llm.prompts().get(2).contains("cannot have a boundary value"), "repair prompt lists the technique error");
        String gapPrompt = llm.prompts().get(4);
        assertTrue(gapPrompt.contains("CI-003") && !gapPrompt.contains("CI-001") && !gapPrompt.contains("CI-002"), gapPrompt);

        var cases = get("/test-cases");
        assertEquals(3, cases.size());
        assertEquals("TC-001", cases.get(0).get("code").asText());
        assertEquals("HIGH", cases.get(0).get("priority").asText());
        assertTrue(cases.get(0).get("automationCandidate").asBoolean());
        assertEquals("NOT_RUN", cases.get(0).get("executionStatus").asText());
        var suites = get("/suites");
        assertEquals("Submit leave", suites.get(0).get("name").asText());
        assertEquals("SYSTEM", suites.get(0).get("testLevel").asText());
        assertEquals(3, suites.get(0).get("caseCount").asInt());
        assertTrue(get("/conditions").get(0).get("coverageItems").get(2).get("covered").asBoolean());
    }

    @Test
    void rejectsCombinedInvalidPartitionsAndUnknownRequirements() throws Exception {
        llm.reply(DESIGN,
            "{\"testCases\":[" + testCase("Both invalid", "NEGATIVE", "\"CI-002\",\"CI-003\"") + "]}",
            "{\"testCases\":[" + testCase("Ghost", "POSITIVE", "\"CI-001\"").replace("[\"REQ-001\"]", "[\"REQ-001\",\"REQ-999\"]") + "]}");
        var run = run("GENERATE_TESTS", Map.of());
        assertEquals("FAILED", run.get("status").asText());
        assertTrue(llm.prompts().get(3).contains("test each invalid partition on its own"), llm.prompts().get(3));
        assertTrue(run.get("error").asText().contains("REQ-999, which is not an approved requirement"), run.get("error").asText());
        assertEquals(0, get("/test-cases").size());
        assertEquals(1, get("/conditions").size(), "design results are kept, so a rerun goes straight to writing");

        llm.reply("{\"testCases\":[" + testCase("Valid", "POSITIVE", "\"CI-001\"") + "," + testCase("Low", "NEGATIVE", "\"CI-002\"") + ","
            + testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        var rerun = run("GENERATE_TESTS", Map.of());
        assertEquals("Every approved requirement already has test conditions", rerun.get("stages").get(0).get("detail").asText());
        assertEquals("No gaps: every coverage item has a test", rerun.get("stages").get(2).get("detail").asText());
    }

    @Test
    void recordsExecutionResultsAndNeedsActualResultOnFailure() throws Exception {
        llm.reply(DESIGN, "{\"testCases\":[" + testCase("Valid", "POSITIVE", "\"CI-001\"") + "," + testCase("Low", "NEGATIVE", "\"CI-002\"") + ","
            + testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());
        String id = get("/test-cases").get(0).get("id").asText();
        mvc.perform(write(patch("/api/test-cases/" + id), session).content("{\"executionStatus\":\"FAILED\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Record the actual result for a failed test, so the defect can be reported."));
        mvc.perform(write(patch("/api/test-cases/" + id), session).content("{\"executionStatus\":\"FAILED\",\"actualResult\":\"Saved with 0 days\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.executionStatus").value("FAILED"));
        assertFalse(get("/test-cases").get(0).get("executedAt").isNull());
    }
}
