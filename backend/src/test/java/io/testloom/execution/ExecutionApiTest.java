package io.testloom.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.testloom.pipeline.GenerateTestsTest;
import io.testloom.support.PipelineTest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class ExecutionApiTest extends PipelineTest {

    @BeforeEach
    void generate() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(GenerateTestsTest.ANALYSIS);
        run("ANALYSE", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session));
        llm.reply(GenerateTestsTest.DESIGN, "{\"testCases\":[" + GenerateTestsTest.testCase("Valid", "POSITIVE", "\"CI-001\"") + ","
            + GenerateTestsTest.testCase("Low", "NEGATIVE", "\"CI-002\"") + "]}", "{\"testCases\":[" + GenerateTestsTest.testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/test-cases/approve-all"), session));
    }

    private JsonNode importFile(String name, String content, String build) throws Exception {
        String out = mvc.perform(multipart("/api/projects/" + project + "/results/import")
                .file(new MockMultipartFile("files", name, "application/xml", content.getBytes(StandardCharsets.UTF_8)))
                .param("build", build).param("environment", "staging").session(session).header("X-TestLoom-Client", "web"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(out);
    }

    private static String junit(String tc1, String tc2, String tc3) {
        return "<testsuites><testsuite name=\"Leave\">"
            + "<testcase name=\"Leave TC-001: valid\" time=\"1.5\">" + tc1 + "</testcase>"
            + "<testcase name=\"Leave TC-002: low\" time=\"0.5\">" + tc2 + "</testcase>"
            + "<testcase name=\"Leave TC-003: high\" time=\"0.7\">" + tc3 + "</testcase>"
            + "<testcase name=\"Leave TC-999: gone\" time=\"0.1\"/>"
            + "<testcase name=\"untagged helper\" time=\"0.1\"/>"
            + "</testsuite></testsuites>";
    }

    @Test
    void importedRunsDefectsAndConfirmationTestingShowInTheReport() throws Exception {
        var first = importFile("junit.xml", junit("", "<failure message=\"Accepted 0 days\"/>", "<skipped/>"), "1.0");
        assertEquals(3, first.get("matched").asInt());
        assertEquals(5, first.get("tests").asInt());
        assertEquals(2, first.get("unmatched").size(), "TC-999 does not exist and one test has no code");
        assertEquals(1, first.get("results").get("FAILED").asInt());

        JsonNode tc2 = null;
        for (var tc : get("/test-cases")) {
            if (tc.get("code").asText().equals("TC-002")) {
                tc2 = tc;
            }
        }
        assertEquals("FAILED", tc2.get("executionStatus").asText());
        assertEquals("Accepted 0 days", tc2.get("actualResult").asText());

        var defect = postJson(session, "/api/projects/" + project + "/defects", Map.of("title", "Zero days accepted", "testCaseCode", "TC-002", "severity", "HIGH"));
        assertEquals("DEF-001", defect.get("code").asText());
        assertEquals("Accepted 0 days", defect.get("actual").asText(), "the defect starts from the test's actual result");
        assertTrue(defect.get("steps").asText().startsWith("1. "));

        var report = get("/test-report");
        var exec = report.get("execution");
        assertEquals("NOT_READY", exec.get("readiness").get("verdict").asText());
        assertEquals("DEF-001", exec.get("failures").get(0).get("defects").get(0).asText());
        assertTrue(report.get("markdown").asText().contains("## 8. Defects"));

        mvc.perform(write(patch("/api/defects/" + defect.get("id").asText()), session).content("{\"status\":\"FIXED\"}")).andExpect(status().isOk());
        importFile("junit.xml", junit("", "", ""), "1.1");
        exec = get("/test-report").get("execution");
        assertEquals("CONFIRMED", exec.get("defects").get("awaitingConfirmation").get(0).get("confirmation").asText());
        assertEquals(2, exec.get("trend").size());
        assertEquals("1.1", exec.get("trend").get(1).get("build").asText());
        assertEquals(100, exec.get("trend").get(1).get("passRatePct").asInt());
        assertEquals(6, get("/executions").size());

        String html = mvc.perform(MockMvcRequestBuilders.get("/api/projects/" + project + "/test-report.html").session(session)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertTrue(html.contains("Results by requirement"));
    }

    @Test
    void manualResultsGoIntoTheTestLog() throws Exception {
        String id = get("/test-cases").get(0).get("id").asText();
        mvc.perform(write(patch("/api/test-cases/" + id), session).content("{\"executionStatus\":\"PASSED\",\"build\":\"2.0\"}")).andExpect(status().isOk());
        var log = get("/executions");
        assertEquals(1, log.size());
        assertEquals("MANUAL", log.get(0).get("source").asText());
        assertEquals("2.0", log.get(0).get("build").asText());
    }

    @Test
    void refusesFilesItCannotRead() throws Exception {
        mvc.perform(multipart("/api/projects/" + project + "/results/import")
                .file(new MockMultipartFile("files", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)))
                .session(session).header("X-TestLoom-Client", "web"))
            .andExpect(status().isBadRequest());
    }
}
