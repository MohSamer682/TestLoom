package io.testloom.core.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.core.execution.ResultParser.Format;
import io.testloom.core.execution.ResultParser.ParsedResult;
import io.testloom.core.model.ExecutionStatus;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResultParserTest {

    private static List<ParsedResult> parse(String name, String content, Format expected) {
        var parsed = ResultParser.parse(name, content.getBytes(StandardCharsets.UTF_8));
        assertEquals(expected, parsed.format());
        return parsed.results();
    }

    @Test
    void readsCypressJunitWithFailuresSkipsAndUnmatchedTests() {
        var results = parse("junit-1.xml", """
            <?xml version="1.0" encoding="UTF-8"?>
            <testsuites name="Mocha Tests" tests="4">
              <testsuite name="Login" tests="4" time="3.2">
                <testcase name="Login TC-001: valid login" classname="TC-001: valid login" time="1.25"/>
                <testcase name="Login TC-002: wrong password" classname="TC-002: wrong password" time="0.8">
                  <failure message="expected 'Welcome' to be visible" type="AssertionError"><![CDATA[AssertionError: expected 'Welcome' to be visible
                    at Context.eval]]></failure>
                </testcase>
                <testcase name="Login TC-003: locked account" classname="x"><skipped/></testcase>
                <testcase name="Login helper smoke" classname="smoke" time="0.1"/>
              </testsuite>
            </testsuites>""", Format.JUNIT_XML);
        assertEquals(4, results.size());
        assertEquals("TC-001", results.get(0).testCaseCode());
        assertEquals(ExecutionStatus.PASSED, results.get(0).status());
        assertEquals(1250L, results.get(0).durationMs());
        assertEquals(ExecutionStatus.FAILED, results.get(1).status());
        assertEquals("AssertionError: expected 'Welcome' to be visible", results.get(1).message());
        assertEquals(ExecutionStatus.NOT_RUN, results.get(2).status());
        assertNull(results.get(3).testCaseCode());
    }

    @Test
    void surefireFlakyFailureCountsAsAPassThatNeededARetry() {
        var results = parse("TEST-LoginTest.xml", """
            <testsuite name="LoginTest" tests="1">
              <testcase name="validLogin" classname="tests.LoginTest TC-004" time="2.0">
                <flakyFailure message="Timed out" type="org.openqa.selenium.TimeoutException"/>
              </testcase>
            </testsuite>""", Format.JUNIT_XML);
        ParsedResult r = results.getFirst();
        assertEquals("TC-004", r.testCaseCode());
        assertEquals(ExecutionStatus.PASSED, r.status());
        assertTrue(r.flaky());
        assertEquals(2, r.attempts());
        assertTrue(r.message().startsWith("Passed after 1 failed try"));
    }

    @Test
    void readsTestngResultsAndSkipsConfigurationMethods() {
        var results = parse("testng-results.xml", """
            <testng-results skipped="1" failed="1" total="3" passed="1">
              <suite name="UI"><test name="UI"><class name="tests.LoginTest">
                <test-method status="PASS" name="setUp" is-config="true" duration-ms="10"/>
                <test-method status="PASS" name="validLogin" description="TC-001: Valid login" duration-ms="1500"/>
                <test-method status="FAIL" name="wrongPassword" description="TC-002: Wrong password" duration-ms="900">
                  <exception class="java.lang.AssertionError"><message><![CDATA[expected [true] but found [false]]]></message></exception>
                </test-method>
                <test-method status="SKIP" name="lockedAccount" description="TC-003: Locked account" duration-ms="0"/>
              </class></test></suite>
            </testng-results>""", Format.TESTNG_XML);
        assertEquals(3, results.size());
        assertEquals(1500L, results.get(0).durationMs());
        assertEquals("java.lang.AssertionError: expected [true] but found [false]", results.get(1).message());
        assertEquals(ExecutionStatus.BLOCKED, results.get(2).status(), "a TestNG skip means a dependency or setup failed");
    }

    @Test
    void readsNestedMochawesomeSuites() {
        var results = parse("mochawesome.json", """
            {"stats":{"tests":2},"results":[{"suites":[{"title":"Cart","tests":[
              {"title":"TC-010: add item","fullTitle":"Cart TC-010: add item","pass":true,"fail":false,"duration":420},
              {"title":"TC-011: remove item","fullTitle":"Cart TC-011: remove item","pass":false,"fail":true,"duration":300,"err":{"message":"Timed out retrying"}}
            ],"suites":[{"tests":[{"title":"TC-012: empty cart","fullTitle":"Cart TC-012","pass":false,"fail":false,"pending":true}],"suites":[]}]}]}]}""",
            Format.MOCHAWESOME_JSON);
        assertEquals(List.of("TC-010", "TC-011", "TC-012"), results.stream().map(ParsedResult::testCaseCode).toList());
        assertEquals("Timed out retrying", results.get(1).message());
        assertEquals(ExecutionStatus.NOT_RUN, results.get(2).status());
    }

    @Test
    void readsAllureResultsAndTreatsBrokenAsFailed() {
        var results = parse("abc-result.json", """
            [{"name":"TC-020: checkout","status":"passed","start":1000,"stop":2500,"statusDetails":{"flaky":true}},
             {"name":"TC-021: pay","status":"broken","start":0,"stop":10,"statusDetails":{"message":"NullPointerException"}}]""",
            Format.ALLURE_JSON);
        assertEquals(1500L, results.get(0).durationMs());
        assertTrue(results.get(0).flaky());
        assertEquals(ExecutionStatus.FAILED, results.get(1).status());
        assertTrue(results.get(1).message().contains("Broken"));
    }

    @Test
    void refusesDoctypesSoNoExternalEntityIsRead() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE t [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><testsuite><testcase name=\"&x;\"/></testsuite>";
        assertThrows(IllegalArgumentException.class, () -> ResultParser.parse("evil.xml", xxe.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void refusesFilesItDoesNotKnow() {
        var e = assertThrows(IllegalArgumentException.class, () -> ResultParser.parse("notes.txt", "hello".getBytes(StandardCharsets.UTF_8)));
        assertTrue(e.getMessage().contains("JUnit XML"));
        assertThrows(IllegalArgumentException.class, () -> ResultParser.parse("x.json", "{\"a\":1}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> ResultParser.parse("x.xml", "<html/>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void codeNeedsAWordBoundary() {
        assertEquals("TC-007", ResultParser.code("TC-007: x"));
        assertNull(ResultParser.code("ATC-007"));
        assertFalse(ResultParser.code(null, "TC-12") != null, "codes have at least three digits");
    }
}
