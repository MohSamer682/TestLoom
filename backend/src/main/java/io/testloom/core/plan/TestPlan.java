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
 * A test plan with the sections ISTQB CTFL v4.0 section 5.1.1 lists (context, assumptions and constraints, stakeholders,
 * communication, risk register, test approach, budget and schedule), plus the suspension and resumption criteria of
 * ISO/IEC/IEEE 29119-3. It is assembled in code from the project's own data (documents, reviewed requirements, chosen
 * techniques), so nothing in it is invented by the model.
 */
public record TestPlan(
    ProjectInfo project,
    List<String> testBasis,
    List<String> inScope,
    List<String> outOfScope,
    List<String> objectives,
    List<String> assumptions,
    List<Role> stakeholders,
    List<String> communication,
    List<RiskEntry> riskRegister,
    List<String> projectRisks,
    List<TestLevel> levels,
    List<TestType> types,
    Map<Technique, List<String>> techniques,
    String prioritization,
    String independence,
    List<String> metrics,
    List<String> entryCriteria,
    ExitCriteria exitCriteria,
    List<String> suspensionCriteria,
    List<String> resumptionCriteria,
    List<String> deliverables,
    String automationApproach,
    List<String> testDataRequirements,
    String budgetAndSchedule) {

    public record ProjectInfo(String name, String description, String sutNotes) {
    }

    public record DocumentRef(String filename, DocumentKind kind) {
    }

    public record RequirementRef(String code, String title, RequirementType type, QualityCharacteristic qualityCharacteristic,
                                 String feature, Priority likelihood, Priority impact, Priority risk, ReviewStatus status) {
    }

    public record ConditionRef(String requirementCode, Technique technique) {
    }

    /** A product risk: one approved requirement, its likelihood and impact, and the risk level they give (CTFL 5.2.1). */
    public record RiskEntry(String code, String title, Priority likelihood, Priority impact, Priority risk, String mitigation) {
    }

    /** A testing stakeholder and what they do (CTFL 1.4.5 roles). */
    public record Role(String role, String responsibility) {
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
            .map(r -> new RiskEntry(r.code(), r.title(), r.likelihood(), r.impact(), r.risk(), mitigation(r.risk())))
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

        List<String> projectRisks = new ArrayList<>(List.of(
            "Drafts written by the AI model may be wrong or incomplete. Mitigation: a tester reviews and approves every requirement and "
                + "test case before it counts, and coverage is counted in code, never by the model.",
            "Open high-severity review findings delay test design. Mitigation: they block the exit criteria until they are resolved."));
        if (project.sutNotes().isBlank()) {
            projectRisks.add("No test environment is described yet. Mitigation: describe it in the project before execution starts.");
        }
        if (requirements.stream().anyMatch(r -> r.status() == ReviewStatus.NEEDS_REVIEW)) {
            projectRisks.add("Some requirements are not reviewed yet and are out of scope until they are.");
        }

        List<String> testData = new ArrayList<>(List.of(
            "Each test case names its test data, taken from the coverage items of its technique (partitions, boundary values, rules, states).",
            "Load the data that each test's preconditions describe before step 1, and reset it as its postconditions describe."));
        if (techniques.containsKey(Technique.BVA_2_VALUE) || techniques.containsKey(Technique.BVA_3_VALUE)) {
            testData.add("Boundary value tests need the exact values at and next to each boundary.");
        }

        String automation = frameworks.isEmpty()
            ? "No automation is planned yet."
            : "Automate the regression candidates chosen by the suitability rules (frequency, stability, risk, data reuse). "
              + "Scripts follow the CTAL-TAE layered architecture: test scripts call business logic (flows and page objects), "
              + "which calls the core libraries (driver, waits, config, logging). Tests are structured and data-driven, "
              + "with environment settings in config files and results published by the CI pipeline.";

        return new TestPlan(project, documents.stream().map(d -> d.filename() + " (" + d.kind() + ")").toList(),
            approved.stream().map(RequirementRef::code).toList(), out, objectives, ASSUMPTIONS, STAKEHOLDERS, COMMUNICATION,
            risks, projectRisks, levels, types, techniques, PRIORITIZATION, INDEPENDENCE, METRICS,
            entry, exit, SUSPENSION, RESUMPTION, deliverables, automation, testData, BUDGET);
    }

    static final List<String> ASSUMPTIONS = List.of(
        "The approved requirements are the agreed test basis. When the documents change, they are analysed again and re-approved.",
        "Expected results come only from the test basis. Where it is silent, a review finding says so instead of a guessed value.",
        "Testing is black-box: no source code is part of the test basis.",
        "TestLoom designs and generates the tests; the team runs them and records the results.");

    static final List<Role> STAKEHOLDERS = List.of(
        new Role("Test manager", "Owns this plan, agrees the exit criteria, and decides with the stakeholders whether residual risks are accepted."),
        new Role("Tester", "Reviews the test basis and the generated requirements and test cases, executes the tests and records the results."),
        new Role("Business analyst or product owner", "Answers review findings and confirms the acceptance criteria."),
        new Role("Developers", "Fix the defects that tests find and support confirmation testing."));

    static final List<String> COMMUNICATION = List.of(
        "Review findings are raised on the requirement they concern and resolved in TestLoom.",
        "Test progress: the coverage report and execution results, available at any time.",
        "Test completion: the test completion report at the end of each test cycle, with exit criteria and residual risks.");

    static final String PRIORITIZATION = "Risk-based (CTFL 5.1.5): tests run in the order of the risk level of the requirements they cover, "
        + "high risk first. A test that sets up the data or state another test needs runs before it.";

    static final String INDEPENDENCE = "Tests are designed from the documents, not from the code, and every generated item is reviewed "
        + "by a tester who did not write it.";

    static final List<String> METRICS = List.of(
        "Requirement coverage and coverage item coverage, per technique.",
        "Execution results: passed, failed, blocked and not run.",
        "Open review findings by severity.",
        "Residual risks per requirement.");

    static final List<String> SUSPENSION = List.of(
        "A defect blocks the main flow of a high-risk requirement, so its other tests cannot run.",
        "The test environment or its test data is unavailable.",
        "The test basis changes for requirements in scope.");

    static final List<String> RESUMPTION = List.of(
        "The blocking defect is fixed and its confirmation test passes.",
        "The environment and test data are available again.",
        "The changed requirements are analysed, reviewed and approved again, and affected tests are updated.");

    static final String BUDGET = "Not estimated in TestLoom. The team sets budget and schedule; the risk register gives the order of work.";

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
        bullets(md, testBasis);
        md.append("\n## 3. Scope\n\n**In scope:** ").append(inScope.isEmpty() ? "none yet" : String.join(", ", inScope)).append("\n\n**Out of scope:**\n\n");
        bullets(md, outOfScope);
        md.append("\n## 4. Test objectives\n\n");
        bullets(md, objectives);
        md.append("\n## 5. Assumptions and constraints\n\n");
        bullets(md, assumptions);
        md.append("\n## 6. Stakeholders\n\n| Role | Responsibility |\n|---|---|\n");
        stakeholders.forEach(r -> md.append("| ").append(r.role()).append(" | ").append(r.responsibility()).append(" |\n"));
        md.append("\n## 7. Communication\n\n");
        bullets(md, communication);
        md.append("\n## 8. Risk register\n\n**Product risks:**\n\n| Requirement | Title | Likelihood | Impact | Risk level | Mitigation |\n|---|---|---|---|---|---|\n");
        riskRegister.forEach(r -> md.append("| ").append(r.code()).append(" | ").append(cell(r.title())).append(" | ")
            .append(words(r.likelihood())).append(" | ").append(words(r.impact())).append(" | ")
            .append(words(r.risk())).append(" | ").append(r.mitigation()).append(" |\n"));
        md.append("\n**Project risks:**\n\n");
        bullets(md, projectRisks);
        md.append("\n## 9. Test approach\n\n**Test levels:** ").append(String.join(", ", levels.stream().map(TestPlan::words).toList()))
            .append("\n\n**Test types:** ").append(String.join(", ", types.stream().map(TestPlan::words).toList()))
            .append("\n\n**Test techniques:**\n\n");
        techniques.forEach((t, codes) -> md.append("- ").append(t.label()).append(": ").append(String.join(", ", codes)).append('\n'));
        md.append("\n**Prioritization:** ").append(prioritization).append("\n\n**Independence of testing:** ").append(independence)
            .append("\n\n**Metrics:**\n\n");
        bullets(md, metrics);
        md.append("\n**Automation:** ").append(automationApproach).append("\n\n");
        md.append("## 10. Entry criteria\n\n");
        bullets(md, entryCriteria);
        md.append("\n## 11. Exit criteria\n\n");
        bullets(md, exitCriteria.describe());
        md.append("\n## 12. Suspension and resumption criteria\n\n**Suspend when:**\n\n");
        bullets(md, suspensionCriteria);
        md.append("\n**Resume when:**\n\n");
        bullets(md, resumptionCriteria);
        md.append("\n## 13. Test deliverables\n\n");
        bullets(md, deliverables);
        md.append("\n## 14. Environment and test data\n\n").append(project.sutNotes().isBlank() ? "Not described yet." : project.sutNotes()).append("\n\n");
        bullets(md, testDataRequirements);
        md.append("\n## 15. Budget and schedule\n\n").append(budgetAndSchedule).append('\n');
        return md.toString();
    }

    private static void bullets(StringBuilder md, List<String> lines) {
        lines.forEach(l -> md.append("- ").append(l).append('\n'));
    }

    static String cell(String s) {
        return s.replace("|", "\\|").replace("\n", " ");
    }
}
