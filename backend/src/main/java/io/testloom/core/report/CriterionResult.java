package io.testloom.core.report;

/** One exit criterion checked against the project's numbers. */
public record CriterionResult(String name, String target, String actual, boolean met) {
}
