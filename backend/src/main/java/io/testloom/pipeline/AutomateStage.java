package io.testloom.pipeline;

import io.testloom.config.TestLoomProperties;
import io.testloom.core.automation.BundleChecks;
import io.testloom.core.automation.FileBlocks;
import io.testloom.core.model.Framework;
import io.testloom.core.model.ReviewStatus;
import io.testloom.llm.LlmRequest;
import io.testloom.scaffold.BundleStore;
import io.testloom.scaffold.BundleStore.BundleFile;
import io.testloom.scaffold.Templates;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.TestCase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Writes page objects, flows and test scripts for the automation candidates into the fixed template (CTAL-TAE). */
@Component
public class AutomateStage implements Stage {

    private final TestCaseStore cases;
    private final BundleStore bundles;
    private final Templates templates;
    private final int maxTokens;

    public AutomateStage(TestCaseStore cases, BundleStore bundles, Templates templates, TestLoomProperties p) {
        this.cases = cases;
        this.bundles = bundles;
        this.templates = templates;
        this.maxTokens = p.llm() == null || p.llm().maxOutputTokens() <= 0 ? 8000 : p.llm().maxOutputTokens();
    }

    @Override
    public StageName name() {
        return StageName.AUTOMATE;
    }

    @Override
    public String run(Context ctx) {
        List<TestCase> candidates = cases.list(ctx.projectId()).stream()
            .filter(t -> t.status() != ReviewStatus.REJECTED && t.automationCandidate()).toList();
        if (candidates.isEmpty()) {
            throw new StageException("No test case is an automation candidate. Generate tests first, or check their automation rationale.");
        }
        Framework f = ctx.framework();
        Set<String> codes = candidates.stream().map(TestCase::code).collect(Collectors.toCollection(TreeSet::new));
        String user = prompt(f, candidates);
        Map<String, String> generated = null;
        BundleChecks.Result checks = null;
        List<String> problems = List.of();
        for (int attempt = 0; attempt < 2; attempt++) {
            ctx.progress().accept(attempt == 0 ? "Writing " + codes.size() + " automated tests" : "Fixing " + problems.size() + " problems");
            String ask = attempt == 0 ? user : user + "\n\nYour previous files had these problems:\n- " + String.join("\n- ", problems)
                + "\nReply again with every file, corrected.";
            String reply = ctx.llm().complete(new LlmRequest(Prompts.AUTOMATE, ask, maxTokens)).text();
            try {
                Map<String, String> files = FileBlocks.parse(reply, Templates.generatedRoots(f));
                BundleChecks.Result r = f == Framework.SELENIUM_JAVA ? BundleChecks.selenium(files, codes) : BundleChecks.cypress(files, codes);
                generated = files;
                checks = r;
                problems = r.warnings();
                if (problems.isEmpty()) {
                    break;
                }
            } catch (IllegalArgumentException e) {
                problems = List.of(e.getMessage());
            }
        }
        if (generated == null) {
            throw new StageException("The model did not return usable files: " + String.join("; ", problems));
        }
        List<BundleFile> files = new ArrayList<>();
        templates.files(f).forEach((path, content) -> files.add(new BundleFile(path, content, false)));
        generated.forEach((path, content) -> files.add(new BundleFile(path, content, true)));
        bundles.insert(ctx.projectId(), f, files, new ArrayList<>(checks.automatedCaseCodes()), checks.warnings());
        return checks.automatedCaseCodes().size() + " of " + codes.size() + " candidates automated in " + generated.size() + " files"
            + (checks.warnings().isEmpty() ? "" : ", " + checks.warnings().size() + " warnings to review");
    }

    static String prompt(Framework f, List<TestCase> candidates) {
        StringBuilder sb = new StringBuilder();
        if (f == Framework.SELENIUM_JAVA) {
            sb.append("""
                Framework: Java 21, Selenium 4, TestNG. The template already has these core classes (do not write them):
                - core.BasePage (abstract): protected open(String path) relative to baseUrl; visible(By); click(By); type(By, String); select(By, String);
                  text(By) returns String; isVisible(By) returns boolean; static testId(String id) returns By for [data-test='id'].
                - core.BaseTest (abstract): test classes extend it; it closes the browser after each test.
                - core.ConfigReader.get(key) for environment values. Test data files may go under src/test/resources/data/.
                Write files only under src/main/java/business/pages/ (package business.pages), src/main/java/business/flows/ (package business.flows)
                and src/test/java/tests/ (package tests).
                Rules (checked by the server):
                - Page objects extend core.BasePage and hold every locator as private static final By, preferring testId("...").
                - Flows compose page objects into user journeys and return values the tests assert on. No locators in flows.
                - Test classes extend core.BaseTest, never import org.openqa.selenium and never use By. Each test is a @Test method whose
                  description starts with its code, e.g. @Test(description = "TC-001: Valid login"). Assert with org.testng.Assert.
                - Use @DataProvider for tests that repeat with several data sets (data-driven). No Thread.sleep, no hard-coded URLs: pages call open("/path").
                - Each public class is in a file of the same name and every file compiles.
                """);
        } else {
            sb.append("""
                Framework: Cypress with TypeScript. The template already has cypress/support/core/BasePage.ts exporting an abstract class BasePage with:
                protected open(path) relative to baseUrl; byTestId(id) returning a Cypress chainable for [data-test="id"]; type(id, text); click(id); text(id).
                Write files only under cypress/pages/, cypress/flows/, cypress/e2e/ (specs named *.cy.ts) and cypress/fixtures/.
                Rules (checked by the server):
                - Page objects extend BasePage (import { BasePage } from '../support/core/BasePage') and are the only place with selectors.
                - Flows compose page objects. Specs never call cy.get, never cy.wait(<number>), never hard-code URLs.
                - Each test is it('TC-001: title', ...) and asserts with .should(...) or expect(...). Use fixtures for data-driven tests.
                """);
        }
        sb.append("\nAutomate these test cases:\n");
        for (TestCase t : candidates) {
            sb.append("\n").append(t.code()).append(": ").append(t.title()).append(" (").append(t.polarity()).append(", ").append(t.technique()).append(")\n")
                .append("  Objective: ").append(t.objective()).append("\n  Preconditions: ").append(t.preconditions()).append('\n');
            for (int i = 0; i < t.steps().size(); i++) {
                var s = t.steps().get(i);
                sb.append("  ").append(i + 1).append(". ").append(s.action());
                if (s.testData() != null && !s.testData().isBlank()) {
                    sb.append(" [data: ").append(s.testData()).append("]");
                }
                sb.append(" => ").append(s.expectedResult()).append('\n');
            }
        }
        return sb.toString();
    }
}
