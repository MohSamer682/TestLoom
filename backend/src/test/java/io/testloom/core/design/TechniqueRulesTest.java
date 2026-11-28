package io.testloom.core.design;

import static io.testloom.core.model.CoverageItemKind.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.model.Technique;
import java.util.List;
import org.junit.jupiter.api.Test;

class TechniqueRulesTest {

    @Test
    void acceptsAThreeValueBoundaryAnalysis() {
        assertTrue(TechniqueRules.check(Technique.BVA_3_VALUE, List.of(BOUNDARY_VALUE, BOUNDARY_VALUE, BOUNDARY_VALUE)).isEmpty());
    }

    @Test
    void rejectsABoundaryValueUnderEquivalencePartitioning() {
        assertEquals(List.of("Equivalence partitioning cannot have a boundary value as a coverage item."),
            TechniqueRules.check(Technique.EQUIVALENCE_PARTITIONING, List.of(VALID_PARTITION, INVALID_PARTITION, BOUNDARY_VALUE)));
    }

    @Test
    void needsThreeValuesForThreeValueBoundaryAnalysis() {
        assertEquals(List.of("Boundary value analysis (3-value) needs at least 3 boundary values; got 2."),
            TechniqueRules.check(Technique.BVA_3_VALUE, List.of(BOUNDARY_VALUE, BOUNDARY_VALUE)));
    }

    @Test
    void needsTwoRulesForADecisionTable() {
        assertEquals(List.of("Decision table testing needs at least 2 decision rules; got 1."),
            TechniqueRules.check(Technique.DECISION_TABLE, List.of(DECISION_RULE)));
    }

    @Test
    void needsAValidTransitionForStateTransitionTesting() {
        assertEquals(List.of("State transition testing needs at least 1 valid transition; got 0."),
            TechniqueRules.check(Technique.STATE_TRANSITION, List.of(STATE, STATE, INVALID_TRANSITION)));
    }

    @Test
    void needsAtLeastOneItem() {
        assertEquals(List.of("Error guessing needs at least one coverage item."),
            TechniqueRules.check(Technique.ERROR_GUESSING, List.of()));
    }

    @Test
    void needsAValidPartitionForEquivalencePartitioning() {
        assertEquals(List.of("Equivalence partitioning needs at least 1 valid partition; got 0."),
            TechniqueRules.check(Technique.EQUIVALENCE_PARTITIONING, List.of(INVALID_PARTITION, INVALID_PARTITION)));
    }

    @Test
    void needsTwoPartitionsForEquivalencePartitioning() {
        assertEquals(List.of("Equivalence partitioning needs at least 2 partitions; got 1."),
            TechniqueRules.check(Technique.EQUIVALENCE_PARTITIONING, List.of(VALID_PARTITION)));
    }

    @Test
    void acceptsChartersForExploratoryTesting() {
        assertTrue(TechniqueRules.check(Technique.EXPLORATORY, List.of(CHARTER)).isEmpty());
        assertEquals(List.of("Exploratory testing (session-based) cannot have a checklist item as a coverage item."),
            TechniqueRules.check(Technique.EXPLORATORY, List.of(CHARTER, CHECKLIST_ITEM)));
    }
}
