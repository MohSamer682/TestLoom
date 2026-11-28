package io.testloom.core.automation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks generated automation code against the CTAL-TAE layered architecture:
 * test scripts call business logic (flows, page objects), which calls the core library.
 * Each rule that fails becomes a warning the tester sees beside the download.
 */
public final class BundleChecks {

    public record Result(List<String> warnings, Set<String> automatedCaseCodes) {
    }

    private static final Pattern CASE_CODE = Pattern.compile("\\bTC-\\d{3,}\\b");
    private static final Pattern SELENIUM_IN_TEST = Pattern.compile("import\\s+org\\.openqa\\.selenium|\\bBy\\.\\w+\\(");
    private static final Pattern HARD_URL = Pattern.compile("\"https?://|'https?://");
    private static final Pattern JAVA_ASSERT = Pattern.compile("\\bAssert\\.|\\bassert[A-Z]\\w*\\(|\\bassertThat\\(|\\bSoftAssert\\b");
    private static final Pattern CY_ASSERT = Pattern.compile("\\.should\\(|\\bexpect\\(");
    private static final Pattern NUMERIC_WAIT = Pattern.compile("cy\\.wait\\(\\s*\\d");

    private BundleChecks() {
    }

    public static Result selenium(Map<String, String> files, Set<String> candidates) {
        List<String> warnings = new ArrayList<>();
        Set<String> named = new TreeSet<>();
        files.forEach((path, source) -> {
            if (!path.endsWith(".java")) {
                return;
            }
            JavaSyntaxChecker.Result syntax = JavaSyntaxChecker.check(path, source);
            warnings.addAll(syntax.problems());
            String fileName = path.substring(path.lastIndexOf('/') + 1, path.length() - ".java".length());
            syntax.publicClass().filter(name -> !name.equals(fileName))
                .ifPresent(name -> warnings.add(path + ": public class " + name + " must be in " + name + ".java."));
            if (path.contains("/pages/") && !source.contains("extends BasePage")) {
                warnings.add(path + ": page objects must extend BasePage.");
            }
            if (source.contains("Thread.sleep")) {
                warnings.add(path + ": replace Thread.sleep with an explicit wait.");
            }
            if (path.startsWith("src/test/")) {
                if (SELENIUM_IN_TEST.matcher(source).find()) {
                    warnings.add(path + ": test scripts must use page objects or flows, not Selenium locators.");
                }
                if (source.contains("@Test") && !JAVA_ASSERT.matcher(source).find()) {
                    warnings.add(path + ": test scripts need at least one assertion (a test without a check passes no matter what).");
                }
                if (HARD_URL.matcher(source).find()) {
                    warnings.add(path + ": move the URL to the environment config instead of hard-coding it.");
                }
                named.addAll(codes(source));
            }
        });
        missing(candidates, named, warnings);
        return new Result(warnings, named);
    }

    public static Result cypress(Map<String, String> files, Set<String> candidates) {
        List<String> warnings = new ArrayList<>();
        Set<String> named = new TreeSet<>();
        files.forEach((path, source) -> {
            if (!path.endsWith(".cy.ts")) {
                return;
            }
            if (source.contains("cy.get(")) {
                warnings.add(path + ": specs must use page objects or flows, not cy.get.");
            }
            if (NUMERIC_WAIT.matcher(source).find()) {
                warnings.add(path + ": replace cy.wait(<number>) with an assertion that waits.");
            }
            if (!CY_ASSERT.matcher(source).find()) {
                warnings.add(path + ": specs need at least one assertion (should or expect).");
            }
            if (HARD_URL.matcher(source).find()) {
                warnings.add(path + ": move the URL to the environment config (baseUrl) instead of hard-coding it.");
            }
            named.addAll(codes(source));
        });
        missing(candidates, named, warnings);
        return new Result(warnings, named);
    }

    private static Set<String> codes(String source) {
        Set<String> found = new TreeSet<>();
        Matcher m = CASE_CODE.matcher(source);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    private static void missing(Set<String> candidates, Set<String> named, List<String> warnings) {
        new TreeSet<>(candidates).stream().filter(code -> !named.contains(code))
            .forEach(code -> warnings.add(code + " is an automation candidate but no test names it."));
    }
}
