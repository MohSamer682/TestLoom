package io.testloom.workflow;

import static io.testloom.workflow.Fixtures.edgeCase;
import static io.testloom.workflow.Fixtures.suites;
import static io.testloom.workflow.Fixtures.testCase;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.testloom.support.PipelineTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** The business analyst and test manager flow through the real API, with a fake model. */
class AnalystFlowTest extends PipelineTest {

    private JsonNode workflow() throws Exception {
        return get("/workflow");
    }

    private ResultActions startRun(String kind) throws Exception {
        return mvc.perform(write(post("/api/projects/" + project + "/runs"), session)
            .content(json.writeValueAsString(Map.of("kind", kind, "providerKeyId", UUID.randomUUID().toString()))));
    }

    private JsonNode comment(String stage, String target, String body) throws Exception {
        var payload = new java.util.HashMap<String, Object>(Map.of("body", body));
        payload.put("targetId", target);
        return postJson(session, "/api/projects/" + project + "/workflow/" + stage + "/comments", payload);
    }

    private ResultActions approve(String stage) throws Exception {
        return mvc.perform(write(post("/api/projects/" + project + "/workflow/" + stage + "/approve"), session));
    }

    private void succeeds(String kind) throws Exception {
        JsonNode run = run(kind, Map.of());
        assertEquals("SUCCEEDED", run.get("status").asText(), run.toString());
    }

    private void analysedAndApproved() throws Exception {
        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        succeeds("BUSINESS_ANALYSIS");
        approve("ANALYSIS").andExpect(status().isNoContent());
    }

    private void planned() throws Exception {
        llm.reply(Fixtures.HEADER,
            suites("FEAT-1", testCase("Submit 5 days", "POSITIVE", "FN-1"), testCase("Submit 21 days", "BOUNDARY", "FN-2"),
                edgeCase("Submit twice at once", "FN-1", "FN-2")),
            suites("FEAT-2", testCase("Approve a pending request", "POSITIVE", "FN-3"), edgeCase("Two managers decide at once", "FN-3")));
        succeeds("PLAN_TESTS");
    }

    @Test
    void theAnalysisNeedsDocumentsAndThePlanNeedsAnApprovedAnalysis() throws Exception {
        startRun("BUSINESS_ANALYSIS").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Add at least one requirements document first."));
        assertNull(workflow().get("analysis").textValue());

        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        succeeds("BUSINESS_ANALYSIS");
        startRun("PLAN_TESTS").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Approve the business analysis before building the test plan on it."));
    }

    @Test
    void analysesTheDocumentsIntoModulesFeaturesAndFunctionalities() throws Exception {
        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        JsonNode run = run("BUSINESS_ANALYSIS", Map.of());
        assertEquals("2 modules, 2 features and 3 functionalities", run.get("stages").get(0).get("detail").asText());
        assertTrue(llm.prompts().get(0).contains("3.1 An employee submits a leave request"));

        JsonNode analysis = workflow().get("analysis");
        assertEquals("DRAFT", analysis.get("status").asText());
        assertEquals(1, analysis.get("version").asInt());
        JsonNode modules = analysis.get("content").get("modules");
        assertEquals("MOD-2", modules.get(1).get("id").asText());
        assertEquals("FN-3", modules.get(1).get("features").get(0).get("functionalities").get(0).get("id").asText());
        assertEquals("Who decides when the manager is on leave?", analysis.get("content").get("openQuestions").get(0).asText());
    }

    @Test
    void commentsGoToTheModelAndBlockApprovalUntilApplied() throws Exception {
        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        succeeds("BUSINESS_ANALYSIS");

        startRun("REVISE_ANALYSIS").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Add a comment saying what should change first."));
        mvc.perform(write(post("/api/projects/" + project + "/workflow/ANALYSIS/comments"), session)
                .content("{\"targetId\":\"FEAT-9\",\"body\":\"Rename it\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("FEAT-9 is not an item of this draft."));

        JsonNode c = comment("ANALYSIS", "FEAT-2", "Approving and rejecting are separate functionalities. This is high priority.");
        assertEquals("OPEN", c.get("status").asText());
        approve("ANALYSIS").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Apply or withdraw the open comment before approving."));

        llm.reply(Fixtures.ANALYSIS_REVISED);
        succeeds("REVISE_ANALYSIS");
        String prompt = llm.prompts().get(1);
        assertTrue(prompt.contains("- C1 on FEAT-2: Approving and rejecting are separate functionalities."), prompt);
        assertTrue(prompt.contains("\"id\":\"FN-3\""), prompt);

        JsonNode analysis = workflow().get("analysis");
        assertEquals(2, analysis.get("version").asInt());
        assertEquals("FN-4", analysis.get("content").get("modules").get(1).get("features").get(0).get("functionalities").get(1).get("id").asText());
        JsonNode applied = analysis.get("comments").get(0);
        assertEquals("APPLIED", applied.get("status").asText());
        assertEquals(2, applied.get("appliedVersion").asInt());
        assertEquals("Split approve and reject into two functionalities and raised the priority.", applied.get("resolution").asText());
        approve("ANALYSIS").andExpect(status().isNoContent());
        assertEquals("APPROVED", workflow().get("analysis").get("status").asText());
    }

    @Test
    void aRevisionThatLeavesACommentUnansweredIsSentBack() throws Exception {
        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        succeeds("BUSINESS_ANALYSIS");
        comment("ANALYSIS", null, "Add a reporting module.");
        comment("ANALYSIS", "FN-1", "Mention the 20 day limit.");
        String onlyC1 = Fixtures.ANALYSIS_REVISED;
        String both = onlyC1.replace("raised the priority.\"}]", "raised the priority.\"},{\"comment\":\"C2\",\"change\":\"Added the limit.\"}]");
        llm.reply(onlyC1, both);
        succeeds("REVISE_ANALYSIS");
        assertTrue(llm.prompts().get(2).contains("Comment C2 has no resolution."));
        assertTrue(llm.prompts().get(1).contains("- C1 on the whole draft: Add a reporting module."));
    }

    @Test
    void withdrawingAnOpenComment() throws Exception {
        addDocument(Fixtures.SRS);
        llm.reply(Fixtures.ANALYSIS);
        succeeds("BUSINESS_ANALYSIS");
        String id = comment("ANALYSIS", "MOD-1", "Typo").get("id").asText();
        mvc.perform(write(delete("/api/projects/" + project + "/workflow/comments/" + id), session)).andExpect(status().isNoContent());
        approve("ANALYSIS").andExpect(status().isNoContent());
    }

    @Test
    void buildsTheTestPlanPerModuleWithSuitesAndCases() throws Exception {
        analysedAndApproved();
        llm.reply(Fixtures.HEADER,
            // First reply for module 1 leaves FN-2 untested, so it goes back with the reason.
            suites("FEAT-1", testCase("Submit 5 days", "POSITIVE", "FN-1")),
            suites("FEAT-1", testCase("Submit 5 days", "POSITIVE", "FN-1"), testCase("Submit 21 days", "BOUNDARY", "FN-2"),
                edgeCase("Submit twice at once", "FN-1", "FN-2")),
            suites("FEAT-2", testCase("Approve a pending request", "POSITIVE", "FN-3"), edgeCase("Two managers decide at once", "FN-3")));
        JsonNode run = run("PLAN_TESTS", Map.of());
        assertEquals("2 suites and 5 test cases, 2 of them edge cases", run.get("stages").get(0).get("detail").asText(), run.toString());
        assertTrue(llm.prompts().get(3).contains("Functionality FN-2 (Refuse an out-of-range request) has no test case."));
        assertTrue(llm.prompts().get(4).contains("Write the suites for module MOD-2 (Approvals)"));

        JsonNode plan = workflow().get("testPlan");
        assertEquals("DRAFT", plan.get("status").asText());
        assertEquals(1, plan.get("basedOn").asInt());
        assertFalse(plan.get("stale").asBoolean());
        assertEquals("Show leave can be requested and decided.", plan.get("content").get("objective").asText());
        JsonNode edge = plan.get("content").get("suites").get(0).get("cases").get(2);
        assertEquals("[\"REGRESSION\",\"UI\"]", edge.get("testTypes").toString());
        assertEquals("Few people submit twice within a second.", edge.get("edgeReason").asText());
        JsonNode suites = plan.get("content").get("suites");
        assertEquals("TS-2", suites.get(1).get("id").asText());
        assertEquals("FEAT-2", suites.get(1).get("featureId").asText());
        assertEquals("TC-4", suites.get(1).get("cases").get(0).get("id").asText());
        assertEquals(3, plan.get("coverage").get("covered").asInt());
        assertEquals(3, plan.get("coverage").get("functionalities").asInt());
    }

    @Test
    void reviewingAndApprovingThePlan() throws Exception {
        analysedAndApproved();
        planned();
        comment("TEST_PLAN", "TC-1", "Use 1 day, the lowest valid value.");
        String revised = """
            {"document":{"objective":"Show leave can be requested and decided.","scope":"All","approach":"System tests",
              "entryCriteria":["Analysis approved"],"exitCriteria":["All HIGH cases pass"],"suites":[
              {"id":"TS-1","featureId":"FEAT-1","name":"Submit leave","description":"","cases":[%s,%s,%s]},
              {"id":"TS-2","featureId":"FEAT-2","name":"Decide","description":"","cases":[%s,%s]}]},
             "resolutions":[{"comment":"C1","change":"TC-1 now submits 1 day."}]}"""
            .formatted(testCase("Submit 1 day", "BOUNDARY", "FN-1").replace("\"new\"", "\"TC-1\""),
                testCase("Submit 21 days", "BOUNDARY", "FN-2").replace("\"new\"", "\"TC-2\""),
                edgeCase("Submit twice at once", "FN-1", "FN-2"), testCase("Approve a pending request", "POSITIVE", "FN-3"), edgeCase("Two managers decide at once", "FN-3"));
        llm.reply(revised);
        succeeds("REVISE_TEST_PLAN");
        assertTrue(llm.prompts().get(llm.prompts().size() - 1).contains("Approved business analysis (the plan must cover it)."));
        JsonNode plan = workflow().get("testPlan");
        assertEquals(2, plan.get("version").asInt());
        assertEquals("Submit 1 day", plan.get("content").get("suites").get(0).get("cases").get(0).get("title").asText());
        assertEquals("TC-1 now submits 1 day.", plan.get("comments").get(0).get("resolution").asText());
        approve("TEST_PLAN").andExpect(status().isNoContent());
        assertEquals("APPROVED", workflow().get("testPlan").get("status").asText());
    }

    @Test
    void changingTheAnalysisMakesThePlanStaleUntilItIsUpdated() throws Exception {
        analysedAndApproved();
        planned();
        comment("ANALYSIS", "FEAT-2", "Split approve and reject.");
        llm.reply(Fixtures.ANALYSIS_REVISED);
        succeeds("REVISE_ANALYSIS");

        assertTrue(workflow().get("testPlan").get("stale").asBoolean());
        approve("TEST_PLAN").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Approve the business analysis before building the test plan on it."));
        approve("ANALYSIS").andExpect(status().isNoContent());
        approve("TEST_PLAN").andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("The analysis changed after this plan was drafted. Update the plan to match it first."));
        assertEquals(java.util.List.of("FN-4"), json.convertValue(workflow().get("testPlan").get("coverage").get("uncovered"), java.util.List.class));

        // No comment is needed to bring a stale plan up to date.
        String updated = """
            {"document":{"objective":"o","scope":"s","approach":"a","entryCriteria":["e"],"exitCriteria":["All HIGH cases pass"],"suites":[
              {"id":"TS-1","featureId":"FEAT-1","name":"Submit","description":"","cases":[%s,%s,%s]},
              {"id":"TS-2","featureId":"FEAT-2","name":"Decide","description":"","cases":[%s,%s,%s]}]},"resolutions":[]}"""
            .formatted(testCase("Submit", "POSITIVE", "FN-1", "FN-2"), testCase("Submit 21 days", "BOUNDARY", "FN-2"),
                edgeCase("Submit twice at once", "FN-1", "FN-2"), testCase("Approve", "POSITIVE", "FN-3"), testCase("Reject", "NEGATIVE", "FN-4"),
                edgeCase("Two managers decide at once", "FN-3", "FN-4"));
        llm.reply(updated);
        JsonNode run = run("REVISE_TEST_PLAN", Map.of());
        assertEquals("Updated to match the analysis", run.get("stages").get(0).get("detail").asText(), run.toString());
        assertTrue(llm.prompts().get(llm.prompts().size() - 1).contains("It changed after this plan was drafted"));
        JsonNode plan = workflow().get("testPlan");
        assertFalse(plan.get("stale").asBoolean());
        assertEquals(2, plan.get("basedOn").asInt());
        approve("TEST_PLAN").andExpect(status().isNoContent());
    }

    @Test
    void aLargePlanIsRevisedInPartsAndOnlyWhereCommented() throws Exception {
        addDocument(Fixtures.SRS);
        // FEAT-1 holds six functionalities, so FEAT-2 goes into a second part.
        String more = java.util.stream.IntStream.range(0, 4).mapToObj(i -> Fixtures.fn("new", "Extra " + i)).collect(java.util.stream.Collectors.joining(","));
        String first = Fixtures.ruled("new", "Refuse an out-of-range request");
        llm.reply(Fixtures.ANALYSIS.replace(first, first + "," + more));
        succeeds("BUSINESS_ANALYSIS");
        approve("ANALYSIS").andExpect(status().isNoContent());
        String[] all = {"FN-1", "FN-2", "FN-3", "FN-4", "FN-5", "FN-6"};
        llm.reply(Fixtures.HEADER,
            suites("FEAT-1", testCase("Submit", "POSITIVE", all), testCase("Submit 21 days", "BOUNDARY", "FN-2"), edgeCase("Submit twice", all)),
            suites("FEAT-2", testCase("Approve", "POSITIVE", "FN-7"), edgeCase("Two managers decide at once", "FN-7")));
        succeeds("PLAN_TESTS");

        comment("TEST_PLAN", "TS-2", "Say that the manager is signed in.");
        llm.reply("""
            {"document":{"objective":"o","scope":"s","approach":"a","entryCriteria":["e"],"exitCriteria":["All HIGH cases pass"],"suites":[
              {"id":"TS-2","featureId":"FEAT-2","name":"Decide","description":"","cases":[%s,%s]}]},
             "resolutions":[{"comment":"C1","change":"Named the manager."}]}"""
            .formatted(testCase("Approve as a signed-in manager", "POSITIVE", "FN-7"), edgeCase("Two managers decide at once", "FN-7")));
        int before = llm.prompts().size();
        succeeds("REVISE_TEST_PLAN");
        assertEquals(before + 1, llm.prompts().size());
        String prompt = llm.prompts().get(before);
        assertTrue(prompt.contains("part 2 of 2 of the plan: the suites of features FEAT-2"), prompt);
        JsonNode plan = workflow().get("testPlan");
        assertEquals("Show leave can be requested and decided.", plan.get("content").get("objective").asText());
        assertEquals("Submit", plan.get("content").get("suites").get(0).get("cases").get(0).get("title").asText());
        assertEquals("Approve as a signed-in manager", plan.get("content").get("suites").get(1).get("cases").get(0).get("title").asText());
        assertEquals("Named the manager.", plan.get("comments").get(0).get("resolution").asText());
    }

    @Test
    void anotherUsersWorkflowIsNotFound() throws Exception {
        var other = signUp();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/projects/" + project + "/workflow").session(other)).andExpect(status().isNotFound());
        mvc.perform(write(post("/api/projects/" + project + "/workflow/ANALYSIS/approve"), other)).andExpect(status().isNotFound());
    }
}
