package io.testloom.core.model;

/**
 * Defect life cycle states named in ISTQB CTFL v4.0 section 5.5. FIXED means the fix is in and the defect waits for
 * confirmation testing (2.2.3); only a passed re-test of the linked test case lets it be closed with confidence.
 */
public enum DefectStatus {
    OPEN, FIXED, REOPENED, DEFERRED, CLOSED, REJECTED, DUPLICATE;

    /** Not fixed yet, or fixed but not confirmed: these appear under "defects not fixed" in the completion report. */
    public boolean unresolved() {
        return this == OPEN || this == FIXED || this == REOPENED || this == DEFERRED;
    }
}
