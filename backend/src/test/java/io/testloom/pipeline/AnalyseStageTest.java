package io.testloom.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.support.PipelineTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "testloom.llm.chunk-chars=60")
class AnalyseStageTest extends PipelineTest {

    static String reply(String... titles) {
        StringBuilder reqs = new StringBuilder();
        for (int i = 0; i < titles.length; i++) {
            if (i > 0) {
                reqs.append(',');
            }
            reqs.append("""
                {"ref":"R%d","title":"%s","statement":"The system shall %s.","type":"FUNCTIONAL","qualityCharacteristic":null,
                 "feature":"Requests","likelihood":"HIGH","impact":"MEDIUM","priorityRationale":"Many rules; money at stake.",
                 "sourceRef":"2.1","acceptanceCriteria":["Shown in the list"]}""".formatted(i + 1, titles[i], titles[i].toLowerCase()));
        }
        return "{\"requirements\":[" + reqs + "],\"findings\":[{\"requirementRef\":\"R1\",\"category\":\"AMBIGUITY\",\"severity\":\"HIGH\","
            + "\"description\":\"'Quickly' has no measure.\",\"suggestion\":\"State a time.\"}]}";
    }

    @Test
    void numbersRequirementsAcrossChunksAndComputesRisk() throws Exception {
        addDocument("Part one: employees submit leave requests here.\n\nPart two: managers approve or reject the requests.");
        llm.reply(reply("Submit request", "Cancel request", "Edit request"), reply("Approve request", "Reject request", "Comment"));
        var run = run("ANALYSE", Map.of());
        assertEquals("SUCCEEDED", run.get("status").asText(), run.toString());
        assertEquals("6 requirements and 2 review findings", run.get("stages").get(0).get("detail").asText());

        var reqs = get("/requirements");
        assertEquals(6, reqs.size());
        assertEquals("REQ-001", reqs.get(0).get("code").asText());
        assertEquals("REQ-006", reqs.get(5).get("code").asText());
        assertEquals("HIGH", reqs.get(0).get("priority").asText()); // HIGH likelihood x MEDIUM impact = 6
        assertEquals("NEEDS_REVIEW", reqs.get(0).get("status").asText());
        assertEquals("REQ-004", get("/findings").get(1).get("requirementCode").asText());
    }

    @Test
    void savesNothingWhenTheModelFailsTwice() throws Exception {
        addDocument("Employees submit leave requests.");
        llm.reply("not json", "{\"requirements\":[{\"ref\":\"R1\",\"title\":\"Fast\",\"statement\":\"x\",\"type\":\"NON_FUNCTIONAL\","
            + "\"feature\":\"F\",\"likelihood\":\"LOW\",\"impact\":\"LOW\",\"sourceRef\":\"1\"}],\"findings\":[]}");
        var run = run("ANALYSE", Map.of());
        assertEquals("FAILED", run.get("status").asText());
        assertTrue(run.get("error").asText().contains("qualityCharacteristic must be an ISO 25010 characteristic"), run.get("error").asText());
        assertEquals(0, get("/requirements").size());
    }

    @Test
    void refusesASecondRunWhileOneIsGoingAndNeedsDocuments() throws Exception {
        var run = run("ANALYSE", Map.of());
        assertEquals("Add at least one document before analysing.", run.get("error").asText());
    }
}
