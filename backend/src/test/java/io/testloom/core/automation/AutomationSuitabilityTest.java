package io.testloom.core.automation;

import static io.testloom.core.model.Priority.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.automation.AutomationSuitability.Factors;
import org.junit.jupiter.api.Test;

class AutomationSuitabilityTest {

    @Test
    void frequentStableRiskyTestsAreCandidates() {
        var a = AutomationSuitability.assess(new Factors(HIGH, HIGH, HIGH, false, true));
        assertTrue(a.candidate());
        assertEquals(10, a.score());
    }

    @Test
    void testsNeedingHumanJudgementStayManual() {
        var a = AutomationSuitability.assess(new Factors(HIGH, HIGH, HIGH, true, false));
        assertFalse(a.candidate());
        assertEquals("Needs human judgement (usability, look and feel or exploration), so it stays manual.", a.reasons().get(0));
    }

    @Test
    void unstableFeaturesWaitUntilTheySettle() {
        var a = AutomationSuitability.assess(new Factors(HIGH, LOW, HIGH, false, false));
        assertFalse(a.candidate());
        assertTrue(a.reasons().contains("The feature still changes often, so scripts would need constant upkeep."));
    }

    @Test
    void rareLowRiskTestsAreNotWorthAutomating() {
        var a = AutomationSuitability.assess(new Factors(LOW, MEDIUM, LOW, false, false));
        assertFalse(a.candidate());
        assertEquals(4, a.score());
    }
}
