package io.testloom.workflow;

/**
 * The test runs a planned case belongs to, so a tester can pick out the regression, integration or API tests.
 * A case can belong to several. ISTQB (CTFL 2.2) calls some of these levels and some types; here they are
 * the labels testers group runs by.
 */
public enum PlanTestType {
    SMOKE, REGRESSION, INTEGRATION, API, UI, END_TO_END, ACCEPTANCE, SECURITY, PERFORMANCE, USABILITY
}
