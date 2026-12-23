package io.testloom.workflow;

import io.testloom.core.model.QualityCharacteristic;

/**
 * The test runs a planned case belongs to, so a tester can pick out the regression, integration or API tests.
 * A case can belong to several. These are working labels, not ISTQB terms, so each case also carries its ISTQB
 * test level and test types (CTFL v4.0, 2.2), worked out in {@link TestSuitePlan.Case}:
 * <ul>
 * <li>INTEGRATION and ACCEPTANCE name test levels (2.2.1); the case's level must agree with them.</li>
 * <li>REGRESSION is a change-related test type (2.2.3).</li>
 * <li>SECURITY, PERFORMANCE and USABILITY are non-functional testing of an ISO/IEC 25010 quality characteristic (2.2.2).</li>
 * <li>SMOKE (a smoke test suite, ISTQB glossary), API, UI and END_TO_END say how or where the case is run, not its type.</li>
 * </ul>
 */
public enum PlanTestType {
    SMOKE, REGRESSION, INTEGRATION, API, UI, END_TO_END, ACCEPTANCE, SECURITY, PERFORMANCE, USABILITY;

    /** The quality characteristic a non-functional label tests, or null for a functional or run label. */
    public QualityCharacteristic qualityCharacteristic() {
        return switch (this) {
            case SECURITY -> QualityCharacteristic.SECURITY;
            case PERFORMANCE -> QualityCharacteristic.PERFORMANCE_EFFICIENCY;
            case USABILITY -> QualityCharacteristic.USABILITY;
            default -> null;
        };
    }
}
