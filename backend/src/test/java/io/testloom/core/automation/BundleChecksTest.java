package io.testloom.core.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BundleChecksTest {

    private static final String PAGE = """
        package business.pages;

        import core.BasePage;
        import org.openqa.selenium.By;

        public class LoginPage extends BasePage {
            private final By user = By.id("user");
            public LoginPage enter(String name) { type(user, name); return this; }
        }
        """;

    private static final String GOOD_TEST = """
        package tests;

        import core.BaseTest;
        import org.testng.Assert;
        import org.testng.annotations.Test;

        public class LoginTest extends BaseTest {
            @Test(description = "TC-001: valid login")
            public void validLogin() {
                Assert.assertTrue(new LoginFlow(driver()).signIn("ana", "secret").isSignedIn());
            }
        }
        """;

    @Test
    void passesALayeredSeleniumBundle() {
        var result = BundleChecks.selenium(Map.of(
            "src/main/java/business/pages/LoginPage.java", PAGE,
            "src/test/java/tests/LoginTest.java", GOOD_TEST), Set.of("TC-001"));
        assertEquals(List.of(), result.warnings());
        assertEquals(Set.of("TC-001"), result.automatedCaseCodes());
    }

    @Test
    void flagsATestThatTalksToSeleniumDirectly() {
        String bad = GOOD_TEST.replace("import core.BaseTest;", "import core.BaseTest;\nimport org.openqa.selenium.By;")
            .replace("public void validLogin() { }", "public void validLogin() { By.id(\"x\"); }");
        var warnings = BundleChecks.selenium(Map.of("src/test/java/tests/LoginTest.java", bad), Set.of("TC-001")).warnings();
        assertTrue(warnings.contains("src/test/java/tests/LoginTest.java: test scripts must use page objects or flows, not Selenium locators."), warnings.toString());
    }

    @Test
    void flagsThreadSleep() {
        String bad = GOOD_TEST.replace("public void validLogin() {", "public void validLogin() throws Exception { Thread.sleep(500);");
        var warnings = BundleChecks.selenium(Map.of("src/test/java/tests/LoginTest.java", bad), Set.of("TC-001")).warnings();
        assertTrue(warnings.contains("src/test/java/tests/LoginTest.java: replace Thread.sleep with an explicit wait."), warnings.toString());
    }

    @Test
    void flagsAPageThatDoesNotExtendBasePage() {
        String bad = PAGE.replace(" extends BasePage", "");
        var warnings = BundleChecks.selenium(Map.of("src/main/java/business/pages/LoginPage.java", bad), Set.of()).warnings();
        assertTrue(warnings.contains("src/main/java/business/pages/LoginPage.java: page objects must extend BasePage."), warnings.toString());
    }

    @Test
    void reportsASyntaxErrorWithItsLine() {
        String bad = "package tests;\n\npublic class Broken {\n    void x( {\n}\n";
        var warnings = BundleChecks.selenium(Map.of("src/test/java/tests/Broken.java", bad), Set.of()).warnings();
        assertTrue(warnings.stream().anyMatch(w -> w.startsWith("src/test/java/tests/Broken.java:4: ")), warnings.toString());
    }

    @Test
    void flagsAClassWhoseNameDoesNotMatchItsFile() {
        var warnings = BundleChecks.selenium(Map.of("src/test/java/tests/Other.java", GOOD_TEST), Set.of("TC-001")).warnings();
        assertTrue(warnings.contains("src/test/java/tests/Other.java: public class LoginTest must be in LoginTest.java."), warnings.toString());
    }

    @Test
    void listsCandidatesNoTestNames() {
        var warnings = BundleChecks.selenium(Map.of("src/test/java/tests/LoginTest.java", GOOD_TEST), Set.of("TC-001", "TC-002")).warnings();
        assertTrue(warnings.contains("TC-002 is an automation candidate but no test names it."), warnings.toString());
    }

    @Test
    void flagsCypressSpecsThatQueryTheDomDirectly() {
        String spec = "describe('Login', () => {\n  it('TC-001: valid login', () => {\n    cy.get('#user').type('a')\n    cy.wait(500)\n  })\n})\n";
        var result = BundleChecks.cypress(Map.of("cypress/e2e/login.cy.ts", spec), Set.of("TC-001"));
        assertTrue(result.warnings().contains("cypress/e2e/login.cy.ts: specs must use page objects or flows, not cy.get."), result.warnings().toString());
        assertTrue(result.warnings().contains("cypress/e2e/login.cy.ts: replace cy.wait(<number>) with an assertion that waits."), result.warnings().toString());
        assertEquals(Set.of("TC-001"), result.automatedCaseCodes());
    }

    @Test
    void flagsSeleniumTestsWithoutAssertionsAndHardCodedUrls() {
        var r = BundleChecks.selenium(java.util.Map.of(
            "src/test/java/tests/LoginTest.java",
            "package tests;\npublic class LoginTest {\n  @Test void tc001() { new LoginFlow().open(\"https://staging.example.com/login\"); }\n}\n"),
            java.util.Set.of());
        org.junit.jupiter.api.Assertions.assertTrue(r.warnings().contains(
            "src/test/java/tests/LoginTest.java: test scripts need at least one assertion (a test without a check passes no matter what)."));
        org.junit.jupiter.api.Assertions.assertTrue(r.warnings().contains(
            "src/test/java/tests/LoginTest.java: move the URL to the environment config instead of hard-coding it."));
    }

    @Test
    void flagsCypressSpecsWithoutAssertionsAndHardCodedUrls() {
        var r = BundleChecks.cypress(java.util.Map.of(
            "cypress/e2e/login.cy.ts", "it('TC-001', () => { cy.visit('https://staging.example.com/login') })\n"),
            java.util.Set.of());
        org.junit.jupiter.api.Assertions.assertTrue(r.warnings().contains(
            "cypress/e2e/login.cy.ts: specs need at least one assertion (should or expect)."));
        org.junit.jupiter.api.Assertions.assertTrue(r.warnings().contains(
            "cypress/e2e/login.cy.ts: move the URL to the environment config (baseUrl) instead of hard-coding it."));
    }
}
