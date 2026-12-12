package io.testloom.core.execution;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.testloom.core.model.ExecutionStatus;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads the result files the generated suites produce in CI: JUnit XML (Cypress junit reporter, Maven Surefire),
 * TestNG's testng-results.xml, Mochawesome JSON and Allure result JSON. Each test is matched to a TestLoom test case
 * by the TC-nnn code the generated scripts put at the start of every test name.
 */
public final class ResultParser {

    public enum Format {
        JUNIT_XML, TESTNG_XML, MOCHAWESOME_JSON, ALLURE_JSON
    }

    /** One test from a result file. testCaseCode is null when the name carries no TC code. */
    public record ParsedResult(String name, String testCaseCode, ExecutionStatus status, Long durationMs, String message, int attempts,
                               boolean flaky) {
    }

    public record Parsed(Format format, List<ParsedResult> results) {
    }

    private static final Pattern CODE = Pattern.compile("\\bTC-\\d{3,}\\b");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_MESSAGE = 4000;

    private ResultParser() {
    }

    public static Parsed parse(String filename, byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8).strip();
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        if (text.startsWith("<")) {
            return xml(filename, content);
        }
        if (text.startsWith("{") || text.startsWith("[")) {
            return json(filename, text);
        }
        throw new IllegalArgumentException(filename + " is not a result file TestLoom reads. Upload JUnit XML, testng-results.xml, Mochawesome JSON or Allure result JSON.");
    }

    // ---- XML: JUnit and TestNG ----

    private static Parsed xml(String filename, byte[] content) {
        Document doc;
        try {
            doc = safeBuilder().parse(new ByteArrayInputStream(content));
        } catch (SAXException | IOException e) {
            throw new IllegalArgumentException(filename + " is not well-formed XML.");
        }
        Element root = doc.getDocumentElement();
        String tag = root.getTagName();
        if (tag.equals("testng-results")) {
            return new Parsed(Format.TESTNG_XML, testng(root));
        }
        if (tag.equals("testsuites") || tag.equals("testsuite")) {
            return new Parsed(Format.JUNIT_XML, junit(root));
        }
        throw new IllegalArgumentException(filename + " has a <" + tag + "> root; expected <testsuites>, <testsuite> or <testng-results>.");
    }

    private static List<ParsedResult> junit(Element root) {
        List<ParsedResult> out = new ArrayList<>();
        NodeList cases = root.getElementsByTagName("testcase");
        for (int i = 0; i < cases.getLength(); i++) {
            Element tc = (Element) cases.item(i);
            String name = tc.getAttribute("name");
            String className = tc.getAttribute("classname");
            Element failure = first(tc, "failure");
            Element error = first(tc, "error");
            boolean skipped = first(tc, "skipped") != null;
            // Surefire's rerunFailingTestsCount writes the failed tries of a test that passed in the end as flakyFailure.
            int flakyTries = count(tc, "flakyFailure") + count(tc, "flakyError");
            int rerunTries = count(tc, "rerunFailure") + count(tc, "rerunError");
            ExecutionStatus status = failure != null || error != null ? ExecutionStatus.FAILED : skipped ? ExecutionStatus.NOT_RUN : ExecutionStatus.PASSED;
            Element problem = failure != null ? failure : error;
            String message = problem == null ? (skipped ? "Skipped by the test runner." : "") : describe(problem);
            if (problem == null && flakyTries > 0) {
                message = "Passed after " + flakyTries + (flakyTries == 1 ? " failed try: " : " failed tries: ") + describe(first(tc, "flakyFailure", "flakyError"));
            }
            out.add(new ParsedResult(name, code(name, className), status, seconds(tc.getAttribute("time")), cap(message),
                1 + flakyTries + rerunTries, flakyTries > 0));
        }
        return out;
    }

    private static List<ParsedResult> testng(Element root) {
        List<ParsedResult> out = new ArrayList<>();
        NodeList methods = root.getElementsByTagName("test-method");
        for (int i = 0; i < methods.getLength(); i++) {
            Element m = (Element) methods.item(i);
            if ("true".equals(m.getAttribute("is-config"))) {
                continue;
            }
            String description = m.getAttribute("description");
            String name = description.isBlank() ? m.getAttribute("name") : description;
            ExecutionStatus status = switch (m.getAttribute("status")) {
                case "PASS" -> ExecutionStatus.PASSED;
                case "FAIL" -> ExecutionStatus.FAILED;
                // TestNG skips a test when a configuration method or a test it depends on failed: it could not run.
                default -> ExecutionStatus.BLOCKED;
            };
            Element exception = first(m, "exception");
            String message = "";
            if (exception != null) {
                Element msg = first(exception, "message");
                message = exception.getAttribute("class") + (msg == null ? "" : ": " + msg.getTextContent().strip());
            } else if (status == ExecutionStatus.BLOCKED) {
                message = "Skipped by TestNG, usually because a setup step or a test it depends on failed.";
            }
            Long duration = m.getAttribute("duration-ms").isBlank() ? null : parseLong(m.getAttribute("duration-ms"));
            out.add(new ParsedResult(name, code(name, m.getAttribute("name")), status, duration, cap(message), 1, false));
        }
        return out;
    }

    // ---- JSON: Mochawesome and Allure ----

    private static Parsed json(String filename, String text) {
        JsonNode root;
        try {
            root = JSON.readTree(text);
        } catch (IOException e) {
            throw new IllegalArgumentException(filename + " is not valid JSON.");
        }
        if (root.has("results") && root.has("stats")) {
            List<ParsedResult> out = new ArrayList<>();
            root.get("results").forEach(r -> mochaSuite(r, out));
            return new Parsed(Format.MOCHAWESOME_JSON, out);
        }
        List<JsonNode> allure = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(allure::add);
        } else {
            allure.add(root);
        }
        if (!allure.isEmpty() && allure.stream().allMatch(n -> n.has("status") && n.has("name"))) {
            return new Parsed(Format.ALLURE_JSON, allure.stream().map(ResultParser::allure).toList());
        }
        throw new IllegalArgumentException(filename + " is JSON but neither a Mochawesome report nor an Allure result file.");
    }

    private static void mochaSuite(JsonNode suite, List<ParsedResult> out) {
        suite.path("tests").forEach(t -> {
            String title = t.path("title").asText();
            String full = t.path("fullTitle").asText(title);
            ExecutionStatus status = t.path("pass").asBoolean() ? ExecutionStatus.PASSED
                : t.path("fail").asBoolean() ? ExecutionStatus.FAILED : ExecutionStatus.NOT_RUN;
            String message = status == ExecutionStatus.FAILED ? t.path("err").path("message").asText("") : status == ExecutionStatus.NOT_RUN ? "Pending or skipped." : "";
            Long duration = t.hasNonNull("duration") ? t.get("duration").asLong() : null;
            out.add(new ParsedResult(full, code(title, full), status, duration, cap(message), 1, false));
        });
        suite.path("suites").forEach(s -> mochaSuite(s, out));
    }

    private static ParsedResult allure(JsonNode n) {
        String name = n.path("name").asText();
        String full = n.path("fullName").asText(name);
        ExecutionStatus status = switch (n.path("status").asText()) {
            case "passed" -> ExecutionStatus.PASSED;
            // Allure marks an assertion failure "failed" and any other exception "broken"; both are failed runs.
            case "failed", "broken" -> ExecutionStatus.FAILED;
            default -> ExecutionStatus.NOT_RUN;
        };
        String message = n.path("statusDetails").path("message").asText("");
        if ("broken".equals(n.path("status").asText())) {
            message = "Broken (error outside an assertion): " + message;
        }
        Long duration = n.has("start") && n.has("stop") ? n.get("stop").asLong() - n.get("start").asLong() : null;
        boolean flaky = n.path("statusDetails").path("flaky").asBoolean(false);
        return new ParsedResult(name, code(name, full), status, duration, cap(message), 1, flaky);
    }

    // ---- helpers ----

    static String code(String... texts) {
        for (String t : texts) {
            if (t == null) {
                continue;
            }
            Matcher m = CODE.matcher(t);
            if (m.find()) {
                return m.group();
            }
        }
        return null;
    }

    private static DocumentBuilder safeBuilder() {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            // Result files come from outside: no DTDs, no external entities.
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b;
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Element first(Element parent, String... tags) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) {
                for (String tag : tags) {
                    if (e.getTagName().equals(tag)) {
                        return e;
                    }
                }
            }
        }
        return null;
    }

    private static int count(Element parent, String tag) {
        int c = 0;
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(tag)) {
                c++;
            }
        }
        return c;
    }

    private static String describe(Element problem) {
        if (problem == null) {
            return "";
        }
        String message = problem.getAttribute("message");
        if (message.isBlank()) {
            String body = problem.getTextContent().strip();
            int line = body.indexOf('\n');
            message = line < 0 ? body : body.substring(0, line);
        }
        String type = problem.getAttribute("type");
        return type.isBlank() || message.startsWith(type) ? message : type + ": " + message;
    }

    private static Long seconds(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Math.round(Double.parseDouble(value.replace(",", "")) * 1000);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String cap(String s) {
        String t = s == null ? "" : s.strip();
        return t.length() <= MAX_MESSAGE ? t : t.substring(0, MAX_MESSAGE - 1) + "…";
    }
}
