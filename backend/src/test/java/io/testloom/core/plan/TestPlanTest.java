package io.testloom.core.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.testloom.core.model.*;
import io.testloom.core.plan.TestPlan.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class TestPlanTest {

    private static final ProjectInfo PROJECT = new ProjectInfo("Leave", "Leave requests", "Staging at staging.example.com");

    private static RequirementRef req(String code, RequirementType type, QualityCharacteristic qc, Priority risk, ReviewStatus status) {
        return new RequirementRef(code, "Title " + code, type, qc, "Requests", risk, status);
    }

    private TestPlan plan() {
        return TestPlan.build(PROJECT,
            List.of(new DocumentRef("leave-srs.pdf", DocumentKind.SRS), new DocumentRef("stories.md", DocumentKind.USER_STORIES)),
            List.of(req("REQ-001", RequirementType.FUNCTIONAL, null, Priority.MEDIUM, ReviewStatus.APPROVED),
                    req("REQ-002", RequirementType.NON_FUNCTIONAL, QualityCharacteristic.PERFORMANCE_EFFICIENCY, Priority.HIGH, ReviewStatus.APPROVED),
                    req("REQ-003", RequirementType.FUNCTIONAL, null, Priority.LOW, ReviewStatus.REJECTED)),
            List.of(new ConditionRef("REQ-001", Technique.BVA_3_VALUE), new ConditionRef("REQ-001", Technique.EQUIVALENCE_PARTITIONING)),
            List.of(Framework.SELENIUM_JAVA),
            ExitCriteria.DEFAULT);
    }

    @Test
    void listsTheTestBasisAndScope() {
        TestPlan p = plan();
        assertEquals(List.of("leave-srs.pdf (SRS)", "stories.md (USER_STORIES)"), p.testBasis());
        assertEquals(List.of("REQ-001", "REQ-002"), p.inScope());
        assertEquals("REQ-003 Title REQ-003 (rejected in review)", p.outOfScope().get(0));
    }

    @Test
    void derivesLevelsAndTypesFromTheBasis() {
        TestPlan p = plan();
        assertEquals(List.of(TestLevel.SYSTEM, TestLevel.ACCEPTANCE), p.levels());
        assertEquals(List.of(TestType.FUNCTIONAL, TestType.NON_FUNCTIONAL, TestType.BLACK_BOX, TestType.REGRESSION), p.types());
    }

    @Test
    void ordersTheRiskRegisterHighestFirst() {
        assertEquals(List.of("REQ-002", "REQ-001"), plan().riskRegister().stream().map(RiskEntry::code).toList());
    }

    @Test
    void rendersEveryIstqbSection() {
        String md = plan().toMarkdown();
        for (String h : List.of("## 1. Context", "## 2. Test basis", "## 3. Scope", "## 4. Test objectives", "## 5. Risk register",
                "## 6. Test approach", "## 7. Entry criteria", "## 8. Exit criteria", "## 9. Test deliverables", "## 10. Environment and test data")) {
            assertTrue(md.contains(h), h);
        }
        assertTrue(md.contains("Boundary value analysis (3-value): REQ-001"));
        assertTrue(md.contains("Requirement coverage of at least 100%"));
        assertTrue(md.contains("No open high-severity review findings."));
        assertFalse(md.contains("Non functional"));
    }
}
