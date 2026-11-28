package io.testloom.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.testloom.support.PipelineTest;
import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class AutomateStageTest extends PipelineTest {

    static final String PAGE = """
        === FILE: src/main/java/business/pages/LeavePage.java ===
        package business.pages;

        import core.BasePage;
        import org.openqa.selenium.By;

        public class LeavePage extends BasePage {
            private static final By DAYS = testId("leave-days");
            private static final By SUBMIT = testId("leave-submit");
            private static final By MESSAGE = testId("leave-message");

            public LeavePage openPage() { open("/leave/new"); return this; }
            public String submit(String days) { type(DAYS, days); click(SUBMIT); return text(MESSAGE); }
        }
        """;

    static String tests(String body) {
        return """
            === FILE: src/test/java/tests/LeaveTest.java ===
            package tests;

            import business.pages.LeavePage;
            import core.BaseTest;
            import org.testng.Assert;
            import org.testng.annotations.Test;

            public class LeaveTest extends BaseTest {
            %s
            }
            """.formatted(body);
    }

    static final String ALL_TESTS = tests("""
            @Test(description = "TC-001: Valid days") public void tc001() { Assert.assertEquals(new LeavePage().openPage().submit("5"), "Request saved"); }
            @Test(description = "TC-002: Too few days") public void tc002() { Assert.assertEquals(new LeavePage().openPage().submit("0"), "Error: at least 1 day"); }
            @Test(description = "TC-003: Too many days") public void tc003() { Assert.assertEquals(new LeavePage().openPage().submit("21"), "Error: at most 20 days"); }
        """);

    @Test
    void writesALayeredSeleniumProjectAndRepairsWarnings() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(GenerateTestsTest.ANALYSIS);
        run("ANALYSE", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session));
        llm.reply(GenerateTestsTest.DESIGN, "{\"testCases\":[" + GenerateTestsTest.testCase("Valid", "POSITIVE", "\"CI-001\"") + ","
            + GenerateTestsTest.testCase("Low", "NEGATIVE", "\"CI-002\"") + "," + GenerateTestsTest.testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());

        String leaky = tests("""
                @Test(description = "TC-001: Valid days") public void tc001() throws Exception { Thread.sleep(500); Assert.assertTrue(true); }
            """);
        llm.reply(PAGE + leaky, PAGE + ALL_TESTS);
        var run = run("AUTOMATE", Map.of("framework", "SELENIUM_JAVA"));
        assertEquals("SUCCEEDED", run.get("status").asText(), run.toString());
        assertEquals("3 of 3 candidates automated in 2 files", run.get("stages").get(0).get("detail").asText());
        assertTrue(llm.prompts().get(llm.prompts().size() - 1).contains("replace Thread.sleep with an explicit wait"));

        var summary = get("/bundles").get(0);
        assertEquals(3, summary.get("automatedCaseCodes").size());
        assertEquals(0, summary.get("warnings").size());
        byte[] zip = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/bundles/" + summary.get("id").asText() + "/download").session(session)).andReturn().getResponse().getContentAsByteArray();
        Set<String> names = new HashSet<>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                names.add(e.getName());
            }
        }
        assertTrue(names.containsAll(Set.of("selenium-tests/pom.xml", "selenium-tests/src/main/java/core/DriverManager.java",
            "selenium-tests/src/test/java/tests/LeaveTest.java", "selenium-tests/.github/workflows/ui-tests.yml")), names.toString());
    }

    @Test
    void refusesFilesOutsideTheAllowedFolders() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(GenerateTestsTest.ANALYSIS);
        run("ANALYSE", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session));
        llm.reply(GenerateTestsTest.DESIGN, "{\"testCases\":[" + GenerateTestsTest.testCase("Valid", "POSITIVE", "\"CI-001\"") + ","
            + GenerateTestsTest.testCase("Low", "NEGATIVE", "\"CI-002\"") + "," + GenerateTestsTest.testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());
        llm.reply("=== FILE: ../../etc/passwd ===\nroot", "=== FILE: src/main/java/core/BasePage.java ===\nclass X {}");
        var run = run("AUTOMATE", Map.of("framework", "SELENIUM_JAVA"));
        assertEquals("FAILED", run.get("status").asText());
        assertTrue(run.get("error").asText().contains("outside the allowed folders"), run.get("error").asText());
    }
}
