package io.testloom.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.testloom.core.model.Priority;
import io.testloom.core.model.TestLevel;
import io.testloom.core.model.TestType;
import io.testloom.workflow.TestSuitePlan.Suite;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorkflowRulesTest {

    private final ObjectMapper json = new ObjectMapper();

    private BusinessAnalysis analysis() throws Exception {
        return WorkflowRules.normalize(json.readValue(Fixtures.ANALYSIS, BusinessAnalysis.class));
    }

    @Test
    void numbersNewItemsAndKeepsReusedIds() throws Exception {
        BusinessAnalysis a = analysis();
        assertEquals(List.of("MOD-1", "FEAT-1", "FN-1", "FN-2", "MOD-2", "FEAT-2", "FN-3"), List.copyOf(WorkflowRules.ids(a)));

        var revised = json.readTree(Fixtures.ANALYSIS_REVISED).get("document");
        BusinessAnalysis b = WorkflowRules.normalize(json.treeToValue(revised, BusinessAnalysis.class));
        assertEquals(List.of("FN-1", "FN-2", "FN-3", "FN-4"), b.functionalities().stream().map(BusinessAnalysis.Functionality::id).toList());
    }

    @Test
    void aDuplicatedIdIsRenumbered() throws Exception {
        String twice = Fixtures.ANALYSIS.replace("\"id\":\"new\",\"name\":\"Leave requests\"", "\"id\":\"MOD-7\",\"name\":\"Leave requests\"")
            .replace("\"id\":\"new\",\"name\":\"Approvals\"", "\"id\":\"MOD-7\",\"name\":\"Approvals\"");
        BusinessAnalysis a = WorkflowRules.normalize(json.readValue(twice, BusinessAnalysis.class));
        assertEquals(List.of("MOD-7", "MOD-8"), a.modules().stream().map(BusinessAnalysis.Module::id).toList());
    }

    @Test
    void rejectsAnAnalysisWithEmptyFeaturesAndNoSource() throws Exception {
        String bad = """
            {"modules":[{"name":"Leave","features":[{"name":"Submit","functionalities":[]},
              {"name":"Decide","priority":"LOW","functionalities":[{"name":"Approve","description":"x"}]}]}]}""";
        List<String> errors = WorkflowRules.validate(json.readValue(bad, BusinessAnalysis.class));
        assertTrue(errors.contains("modules[0].features[0] needs likelihood and impact (HIGH, MEDIUM or LOW): its risk level is likelihood x impact."), errors.toString());
        assertTrue(errors.contains("modules[0].features[0] needs at least one functionality."), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.startsWith("modules[0].features[1].functionalities[0].sourceRef")), errors.toString());
    }

    @Test
    void suitesMustCoverEveryFunctionalityOfTheirFeatureOnly() throws Exception {
        BusinessAnalysis a = analysis();
        // FN-3 belongs to FEAT-2, so a FEAT-1 case may not claim it, and FN-2 is left untested.
        var reply = json.readValue(Fixtures.suites("FEAT-1", Fixtures.testCase("Submit", "POSITIVE", "FN-1", "FN-3")),
            PlanTestsStage.SuitesReply.class);
        List<String> errors = WorkflowRules.validateSuites(reply.suites(), a, a.modules().get(0).features());
        assertTrue(errors.contains("suites[0].cases[0].functionalityIds has FN-3, which is not a functionality of FEAT-1."), errors.toString());
        assertTrue(errors.contains("Functionality FN-2 (Refuse an out-of-range request) has no test case."), errors.toString());
    }

    @Test
    void aSuiteForAnotherModulesFeatureIsRefused() throws Exception {
        BusinessAnalysis a = analysis();
        var reply = json.readValue(Fixtures.suites("FEAT-2", Fixtures.testCase("Approve", "POSITIVE", "FN-3")), PlanTestsStage.SuitesReply.class);
        List<String> errors = WorkflowRules.validateSuites(reply.suites(), a, a.modules().get(0).features());
        assertTrue(errors.get(0).startsWith("suites[0].featureId FEAT-2 is not one of FEAT-1"), errors.toString());
        assertTrue(errors.contains("Feature FEAT-1 (Submit leave) has no suite."), errors.toString());
    }

    @Test
    void coverageIsCountedFromTheCases() throws Exception {
        BusinessAnalysis a = analysis();
        List<Suite> suites = json.readValue(Fixtures.suites("FEAT-1", Fixtures.testCase("Submit", "POSITIVE", "FN-1")),
            PlanTestsStage.SuitesReply.class).suites();
        TestSuitePlan plan = WorkflowRules.normalize(new TestSuitePlan("o", "s", "a", List.of("e"), List.of("All cases pass"), suites));
        assertEquals(new WorkflowRules.Coverage(3, 1, List.of("FN-2", "FN-3")), WorkflowRules.coverage(plan, a));
        assertEquals("TS-1", plan.suites().get(0).id());
        assertEquals("TC-1", plan.cases().get(0).id());
    }

    @Test
    void everyCommentNeedsAResolution() {
        var errors = ReviseStage.resolutionErrors(List.of(new ReviseStage.Resolution("C1", "Done"), new ReviseStage.Resolution("C9", "x")),
            new java.util.LinkedHashSet<>(List.of("C1", "C2")));
        assertEquals(List.of("resolutions has comment C9, which is not one of C1, C2.", "Comment C2 has no resolution."), errors);
    }

    @Test
    void featurePriorityIsLikelihoodTimesImpact() throws Exception {
        BusinessAnalysis a = analysis();
        assertEquals(List.of(Priority.HIGH, Priority.MEDIUM), a.features().stream().map(BusinessAnalysis.Feature::priority).toList());
    }

    @Test
    void aRuleNeedsACaseThatBreaksIt() throws Exception {
        BusinessAnalysis a = analysis();
        var reply = json.readValue(Fixtures.suites("FEAT-1", Fixtures.testCase("Submit", "POSITIVE", "FN-1", "FN-2"),
            Fixtures.edgeCase("Submit twice", "FN-1", "FN-2")), PlanTestsStage.SuitesReply.class);
        List<String> errors = WorkflowRules.validateSuites(reply.suites(), a, a.modules().get(0).features());
        assertEquals(List.of("Functionality FN-2 (Refuse an out-of-range request) has business rules but only positive cases: add a NEGATIVE "
            + "or BOUNDARY case that breaks a rule (invalid partition or boundary, CTFL 4.2)."), errors);
    }

    @Test
    void boundaryCasesUseBoundaryValueAnalysis() throws Exception {
        BusinessAnalysis a = analysis();
        String wrong = Fixtures.testCase("Submit 21 days", "BOUNDARY", "FN-2").replace("BVA_2_VALUE", "ERROR_GUESSING").replace("5 days", "");
        var reply = json.readValue(Fixtures.suites("FEAT-1", Fixtures.testCase("Submit", "POSITIVE", "FN-1"), wrong), PlanTestsStage.SuitesReply.class);
        List<String> errors = WorkflowRules.validateSuites(reply.suites(), a, a.modules().get(0).features());
        assertTrue(errors.contains("suites[0].cases[1] is a BOUNDARY case, so its technique is BVA_2_VALUE or BVA_3_VALUE."), errors.toString());
        assertTrue(errors.contains("suites[0].cases[1] is a BOUNDARY case: testData must give the exact boundary values."), errors.toString());
    }

    private List<String> check(String... cases) throws Exception {
        BusinessAnalysis a = analysis();
        return WorkflowRules.validateSuites(json.readValue(Fixtures.suites("FEAT-1", cases), PlanTestsStage.SuitesReply.class).suites(), a,
            a.modules().get(0).features());
    }

    @Test
    void everyFunctionalityNeedsAnEdgeCaseWithItsReason() throws Exception {
        String submit = Fixtures.testCase("Submit", "POSITIVE", "FN-1");
        String limit = Fixtures.testCase("Submit 21 days", "BOUNDARY", "FN-2");
        assertEquals(List.of("Functionality FN-2 (Refuse an out-of-range request) has no EDGE case: add one for a situation users rarely or never expect to reach."),
            check(submit, limit, Fixtures.edgeCase("Submit twice", "FN-1")));
        assertEquals(List.of("suites[0].cases[2] is an EDGE case: edgeReason must say why users rarely reach this situation."),
            check(submit, limit, Fixtures.testCase("Submit twice", "EDGE", "FN-1", "FN-2")));
        assertEquals(List.of(), check(submit, limit, Fixtures.edgeCase("Submit twice", "FN-1", "FN-2")));
    }

    @Test
    void casesNameTheirTestTypesAndEverySuiteHasRegression() throws Exception {
        String typed = "\"testTypes\":[\"UI\",\"REGRESSION\"]";
        String[] cases = {Fixtures.testCase("Submit", "POSITIVE", "FN-1").replace(typed, "\"testTypes\":[]"),
            Fixtures.testCase("Submit 21 days", "BOUNDARY", "FN-2").replace(typed, "\"testTypes\":[\"API\"]"),
            Fixtures.edgeCase("Submit twice", "FN-1", "FN-2").replace(typed, "\"testTypes\":[\"API\"]")};
        List<String> errors = check(cases);
        assertEquals(2, errors.size(), errors.toString());
        assertTrue(errors.get(0).startsWith("suites[0].cases[0].testTypes must name at least one of SMOKE, REGRESSION, INTEGRATION, API"), errors.toString());
        assertTrue(errors.get(1).startsWith("suites[0] has no REGRESSION case"), errors.toString());
    }

    @Test
    void onlyIntegrationAndEndToEndCasesReachOtherFeatures() throws Exception {
        String limit = Fixtures.testCase("Submit 21 days", "BOUNDARY", "FN-2");
        String edge = Fixtures.edgeCase("Submit twice", "FN-1", "FN-2");
        String across = Fixtures.testCase("Submit, then approve", "POSITIVE", "FN-1", "FN-3").replace("\"UI\"", "\"INTEGRATION\"");
        assertEquals(List.of(), check(across, limit, edge));
        String elsewhere = across.replace("\"FN-1\",\"FN-3\"", "\"FN-3\"");
        assertTrue(check(across, elsewhere, limit, edge).contains("suites[0].cases[1].functionalityIds must name at least one functionality of FEAT-1."));
    }

    @Test
    void aPlanSavedBeforeTestTypesStillReads() throws Exception {
        var old = json.readValue("{\"id\":\"TC-1\",\"title\":\"Submit\",\"functionalityIds\":[\"FN-1\"],\"type\":\"POSITIVE\"}", TestSuitePlan.Case.class);
        assertEquals(List.of(), old.testTypes());
    }

    @Test
    void exitCriteriaMustBeMeasurable() {
        var errors = WorkflowRules.validate(new WorkflowRules.PlanHeader("o", "s", "a", List.of("e"), List.of("Quality is good", "No open HIGH defects", "95% of cases pass")));
        assertEquals(List.of("exitCriteria[0] is not measurable: give a number or percentage, or say all, every or no (CTFL 5.1.3)."), errors);
    }

    @Test
    void edgeCasesUseATechniqueThatFindsRareSituations() throws Exception {
        BusinessAnalysis a = analysis();
        String wrong = Fixtures.edgeCase("Submit twice", "FN-1").replace("ERROR_GUESSING", "EQUIVALENCE_PARTITIONING");
        var reply = json.readValue(Fixtures.suites("FEAT-1", Fixtures.testCase("Submit", "POSITIVE", "FN-1", "FN-2"),
            Fixtures.testCase("Submit 21 days", "BOUNDARY", "FN-2"), wrong, Fixtures.edgeCase("Expire", "FN-2")), PlanTestsStage.SuitesReply.class);
        List<String> errors = WorkflowRules.validateSuites(reply.suites(), a, a.modules().get(0).features());
        assertEquals(List.of("suites[0].cases[2] is an EDGE case, so its technique is ERROR_GUESSING (an anticipated failure), BVA_2_VALUE or "
            + "BVA_3_VALUE (an extreme value at a stated limit) or STATE_TRANSITION (an unexpected order of events)."), errors);
    }

    @Test
    void theTestLevelMustAgreeWithTheLabels() throws Exception {
        String base = Fixtures.testCase("Hand over", "POSITIVE", "FN-1");
        TestSuitePlan.Case integration = json.readValue(base.replace("[\"UI\",\"REGRESSION\"]", "[\"INTEGRATION\"],\"level\":\"SYSTEM\""), TestSuitePlan.Case.class);
        assertEquals(List.of("x is labelled INTEGRATION, so its level is COMPONENT_INTEGRATION (between this system's own modules) or "
            + "SYSTEM_INTEGRATION (with an external system or service)."), WorkflowRules.levelErrors("x", integration));
        TestSuitePlan.Case acceptance = json.readValue(base.replace("\"testTypes\"", "\"level\":\"ACCEPTANCE\",\"testTypes\""), TestSuitePlan.Case.class);
        assertEquals(List.of("x has level ACCEPTANCE, so testTypes includes ACCEPTANCE."), WorkflowRules.levelErrors("x", acceptance));
        TestSuitePlan.Case unit = json.readValue(base.replace("\"testTypes\"", "\"level\":\"COMPONENT\",\"testTypes\""), TestSuitePlan.Case.class);
        assertEquals(List.of("x.level must be SYSTEM, COMPONENT_INTEGRATION, SYSTEM_INTEGRATION or ACCEPTANCE."), WorkflowRules.levelErrors("x", unit));
    }

    @Test
    void istqbLevelAndTypesComeFromTheLabels() throws Exception {
        String base = Fixtures.testCase("Load", "POSITIVE", "FN-1");
        TestSuitePlan.Case old = json.readValue(base.replace("[\"UI\",\"REGRESSION\"]", "[\"INTEGRATION\",\"REGRESSION\"]"), TestSuitePlan.Case.class);
        assertEquals(TestLevel.COMPONENT_INTEGRATION, old.level());
        assertEquals(List.of(TestType.FUNCTIONAL, TestType.BLACK_BOX, TestType.REGRESSION), old.istqbTypes());
        TestSuitePlan.Case perf = json.readValue(base.replace("[\"UI\",\"REGRESSION\"]", "[\"PERFORMANCE\",\"API\"]")
            .replace("\"testTypes\"", "\"istqbTypes\":[\"WHITE_BOX\"],\"testTypes\""), TestSuitePlan.Case.class);
        assertEquals(TestLevel.SYSTEM, perf.level());
        assertEquals(List.of(TestType.NON_FUNCTIONAL, TestType.BLACK_BOX), perf.istqbTypes());
    }
}
