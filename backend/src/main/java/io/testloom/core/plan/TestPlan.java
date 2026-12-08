package io.testloom.core.plan;

import io.testloom.core.model.DocumentKind;
import io.testloom.core.model.Framework;
import io.testloom.core.model.Priority;
import io.testloom.core.model.QualityCharacteristic;
import io.testloom.core.model.RequirementType;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import io.testloom.core.model.TestType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * A test plan with the sections ISTQB CTFL v4.0 section 5.1.1 lists. It is assembled in code from the
 * project's own data (documents, reviewed requirements, chosen techniques), so nothing in it is invented by the model.
 */
public record TestPlan(
    ProjectInfo project,
    List<String> testBasis,
    List<String> inScope,
    List<String> outOfScope,
    List<String> objectives,
    List<RiskEntry> riskRegister,
    List<TestLevel> levels,
    List<TestType> types,
    Map<Technique, List<String>> techniques,
    List<String> entryCriteria,
    ExitCriteria exitCriteria,
    List<String> deliverables,
    String automationApproach) {

    public record ProjectInfo(String name, String description, String sutNotes) {
    }

    public record DocumentRef(String filename, DocumentKind kind) {
    }

    public record RequirementRef(String code, String title, RequirementType type, QualityCharacteristic qualityCharacteristic,
                                 String feature, Priority risk, ReviewStatus status) {
    }

    public record ConditionRef(String requirementCode, Technique technique) {
    }

    public record RiskEntry(String code, String title, Priority risk, String mitigation) {
    }

    static final List<String> NON_GOALS = List.of(
        "White-box testing (statement and branch coverage): no source code is part of the test basis.",
        "Running the automated suites against the system: TestLoom generates them, the team runs them.");

    public static TestPlan build(ProjectInfo project, List<DocumentRef> documents, List<RequirementRef> requirements,
                                 List<ConditionRef> conditions, List<Framework> frameworks, ExitCriteria exit) {
        List<RequirementRef> approved = requirements.stream().filter(r -> r.status() == ReviewStatus.APPROVED).toList();

        List<String> out = new ArrayList<>();
        requirements.stream().filter(r -> r.status() == ReviewStatus.REJECTED)
            .forEach(r -> out.add(r.code() + " " + r.title() + " (rejected in review)"));
        requirements.stream().filter(r -> r.status() == ReviewStatus.NEEDS_REVIEW)
            .forEach(r -> out.add(r.code() + " " + r.title() + " (not yet reviewed)"));
        out.addAll(NON_GOALS);

        List<String> objectives = new ArrayList<>();
        objectives.add("Verify that every approved requirement is met (" + approved.size() + " requirements).");
        objectives.add("Find defects in the test basis early through review (static testing) before tests are designed.");
        TreeSet<QualityCharacteristic> qcs = new TreeSet<>();
        approved.stream().map(RequirementRef::qualityCharacteristic).filter(Objects::nonNull).forEach(qcs::add);
        if (!qcs.isEmpty()) {
            objectives.add("Evaluate the quality characteristics the basis names: " + String.join(", ", qcs.stream().map(TestPlan::words).toList()) + ".");
        }
        objectives.add("Reduce product risk by testing high-risk requirements first and most thoroughly.");

        List<RiskEntry> risks = approved.stream()
            .sorted(Comparator.comparing(RequirementRef::risk).thenComparing(RequirementRef::code))
            .map(r -> new RiskEntry(r.code(), r.title(), r.risk(), mitigation(r.risk())))
            .toList();

        List<TestLevel> levels = new ArrayList<>(List.of(TestLevel.SYSTEM));
        if (documents.stream().anyMatch(d -> d.kind() == DocumentKind.USER_STORIES)
                || conditions.stream().anyMatch(c -> c.technique() == Technique.ACCEPTANCE_CRITERIA)) {
            levels.add(TestLevel.ACCEPTANCE);
        }

        List<TestType> types = new ArrayList<>();
        if (approved.stream().anyMatch(r -> r.type() != RequirementType.NON_FUNCTIONAL)) {
            types.add(TestType.FUNCTIONAL);
        }
        if (approved.stream().anyMatch(r -> r.type() == RequirementType.NON_FUNCTIONAL)) {
            types.add(TestType.NON_FUNCTIONAL);
        }
        types.add(TestType.BLACK_BOX);
        if (!frameworks.isEmpty()) {
            types.add(TestType.REGRESSION);
        }

        Map<Technique, List<String>> techniques = new LinkedHashMap<>();
        for (Technique t : Technique.values()) {
            List<String> codes = conditions.stream().filter(c -> c.technique() == t).map(ConditionRef::requirementCode).distinct().sorted().toList();
            if (!codes.isEmpty()) {
                techniques.put(t, codes);
            }
        }

        List<String> entry = List.of(
            "The test basis is available and has been reviewed; review findings are recorded.",
            "Requirements to be tested are approved by the tester.",
            "A test environment matching the notes below is available, with test data loaded.",
            "Test cases for the scope are designed, reviewed and approved.");

        List<String> deliverables = new ArrayList<>(List.of(
            "This test plan", "Review findings on the test basis", "Test conditions and coverage items",
            "Manual test cases grouped in test suites", "Traceability matrix (requirement to test case)",
            "Coverage report", "Test completion report"));
        frameworks.forEach(f -> deliverables.add(switch (f) {
            case SELENIUM_JAVA -> "Selenium + Java (TestNG) automation project";
            case CYPRESS_TS -> "Cypress (TypeScript) automation project";
        }));

        String automation = frameworks.isEmpty()
            ? "No automation is planned yet."
            : "Automate the regression candidates chosen by the suitability rules (frequency, stability, risk, data reuse). "
              + "Scripts follow the CTAL-TAE layered architecture: test scripts call business logic (flows and page objects), "
              + "which calls the core libraries (driver, waits, config, logging). Tests are structured and data-driven, "
              + "with environment settings in config files and results published by the CI pipeline.";

        return new TestPlan(project, documents.stream().map(d -> d.filename() + " (" + d.kind() + ")").toList(),
            approved.stream().map(RequirementRef::code).toList(), out, objectives, risks, levels, types, techniques,
            entry, exit, deliverables, automation);
    }

    private static String mitigation(Priority risk) {
        return switch (risk) {
            case HIGH -> "Test first; apply every relevant technique; review each test; automate for regression.";
            case MEDIUM -> "Cover each condition with at least one technique.";
            case LOW -> "Cover the main path; extra tests if time allows.";
        };
    }

    static String words(Enum<?> e) {
        String s = e.name().replace('_', ' ').toLowerCase()
                .replace("non functional", "non-functional").replace("black box", "black-box").replace("white box", "white-box");
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public String toMarkdown() {
        StringBuilder md = new StringBuilder("# Test plan: ").append(project.name()).append("\n\n");
        md.append("## 1. Context\n\n").append(project.description()).append("\n\n");
        md.append("## 2. Test basis\n\n");
        testBasis.forEach(b -> md.append("- ").append(b).append('\n'));
        md.append("\n## 3. Scope\n\n**In scope:** ").append(inScope.isEmpty() ? "none yet" : String.join(", ", inScope)).append("\n\n**Out of scope:**\n\n");
        outOfScope.forEach(o -> md.append("- ").append(o).append('\n'));
        md.append("\n## 4. Test objectives\n\n");
        objectives.forEach(o -> md.append("- ").append(o).append('\n'));
        md.append("\n## 5. Risk register\n\n| Requirement | Title | Risk level | Mitigation |\n|---|---|---|---|\n");
        riskRegister.forEach(r -> md.append("| ").append(r.code()).append(" | ").append(cell(r.title())).append(" | ")
            .append(words(r.risk())).append(" | ").append(r.mitigation()).append(" |\n"));
        md.append("\n## 6. Test approach\n\n**Test levels:** ").append(String.join(", ", levels.stream().map(TestPlan::words).toList()))
            .append("\n\n**Test types:** ").append(String.join(", ", types.stream().map(TestPlan::words).toList()))
            .append("\n\n**Test techniques:**\n\n");
        techniques.forEach((t, codes) -> md.append("- ").append(t.label()).append(": ").append(String.join(", ", codes)).append('\n'));
        md.append("\n**Automation:** ").append(automationApproach).append("\n\n");
        md.append("## 7. Entry criteria\n\n");
        entryCriteria.forEach(e -> md.append("- ").append(e).append('\n'));
        md.append("\n## 8. Exit criteria\n\n");
        exitCriteria.describe().forEach(e -> md.append("- ").append(e).append('\n'));
        md.append("\n## 9. Test deliverables\n\n");
        deliverables.forEach(d -> md.append("- ").append(d).append('\n'));
        md.append("\n## 10. Environment and test data\n\n").append(project.sutNotes().isBlank() ? "Not described yet." : project.sutNotes()).append('\n');
        return md.toString();
    }

    static String cell(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }
}
