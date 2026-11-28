package io.testloom.core.risk;

import static io.testloom.core.model.Priority.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RiskLevelTest {

    @Test
    void combinesLikelihoodAndImpact() {
        assertEquals(HIGH, RiskLevel.of(HIGH, HIGH));
        assertEquals(HIGH, RiskLevel.of(MEDIUM, HIGH));
        assertEquals(HIGH, RiskLevel.of(HIGH, MEDIUM));
        assertEquals(MEDIUM, RiskLevel.of(LOW, HIGH));
        assertEquals(MEDIUM, RiskLevel.of(MEDIUM, MEDIUM));
        assertEquals(LOW, RiskLevel.of(LOW, MEDIUM));
        assertEquals(LOW, RiskLevel.of(LOW, LOW));
    }

    @Test
    void scoresOneToNine() {
        assertEquals(9, RiskLevel.score(HIGH, HIGH));
        assertEquals(1, RiskLevel.score(LOW, LOW));
    }
}
