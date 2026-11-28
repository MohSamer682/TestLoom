package io.testloom.core.coverage;

import io.testloom.core.model.CoverageItemKind;
import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import java.util.List;

/** Coverage of a project, counted from the links between requirements, coverage items and test cases. */
public record CoverageReport(
    Ratio requirements,
    Ratio items,
    List<TechniqueCoverage> techniques,
    List<MatrixRow> matrix,
    List<String> testCaseCodes,
    List<UncoveredItem> uncoveredItems) {

    public record TechniqueCoverage(Technique technique, List<Measure> measures) {
    }

    public record MatrixRow(String code, String title, Priority priority, List<String> testCaseCodes) {
    }

    public record UncoveredItem(String code, CoverageItemKind kind, String description, String requirementCode, Technique technique) {
    }
}
