package io.testloom.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.testloom.pipeline.GenerateTestsTest;
import io.testloom.support.PipelineTest;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReportApiTest extends PipelineTest {

    @Test
    void coveragePlanAndCompletionReportFollowTheData() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(GenerateTestsTest.ANALYSIS.replace("\"findings\":[]",
            "\"findings\":[{\"requirementRef\":\"R1\",\"category\":\"OMISSION\",\"severity\":\"HIGH\",\"description\":\"Half days?\",\"suggestion\":\"Say.\"}]"));
        run("ANALYSE", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session));
        llm.reply(GenerateTestsTest.DESIGN, "{\"testCases\":[" + GenerateTestsTest.testCase("Valid", "POSITIVE", "\"CI-001\"") + ","
            + GenerateTestsTest.testCase("Low", "NEGATIVE", "\"CI-002\"") + "]}", "{\"testCases\":[" + GenerateTestsTest.testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());

        var coverage = get("/coverage");
        assertEquals(1, coverage.get("requirements").get("covered").asInt());
        assertEquals(3, coverage.get("items").get("covered").asInt());

        var plan = get("/test-plan");
        assertEquals("REQ-001", plan.get("plan").get("inScope").get(0).asText());
        assertTrue(plan.get("markdown").asText().contains("Equivalence partitioning: REQ-001"));

        var report = get("/test-report");
        assertFalse(report.get("report").get("exitCriteriaMet").asBoolean(), "nothing executed yet and a high finding is open");
        assertEquals(3, report.get("report").get("execution").get("NOT_RUN").asInt());

        for (var tc : get("/test-cases")) {
            mvc.perform(write(patch("/api/test-cases/" + tc.get("id").asText()), session).content("{\"status\":\"APPROVED\",\"executionStatus\":\"PASSED\"}"));
        }
        mvc.perform(write(patch("/api/findings/" + get("/findings").get(0).get("id").asText()), session).content("{\"resolved\":true}"));
        var done = get("/test-report");
        assertTrue(done.get("report").get("exitCriteriaMet").asBoolean(), done.get("markdown").asText());
        assertTrue(done.get("markdown").asText().contains("All exit criteria are met."));
    }
}
