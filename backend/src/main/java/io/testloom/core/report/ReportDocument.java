package io.testloom.core.report;

import io.testloom.core.model.DefectSeverity;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.report.ExecutionReport.BuildResult;
import io.testloom.core.report.ExecutionReport.DefectLine;
import io.testloom.core.report.ExecutionReport.Group;
import io.testloom.core.report.ExecutionReport.Metric;
import io.testloom.core.report.ExecutionReport.RequirementResult;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The full test report as one document, in the order of a test completion report (ISTQB CTFL v4.0 section 5.3.2,
 * ISO/IEC/IEEE 29119-3): identity, summary and recommendation, results against the exit criteria, results per
 * requirement, failures, impediments, defects not fixed, stability, coverage, metrics, residual risks and lessons learned.
 * Rendered as Markdown and as a single self-contained HTML file that prints cleanly to PDF.
 */
public final class ReportDocument {

    public record Identity(String project, String description, String environmentNotes, Instant generatedAt) {
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private ReportDocument() {
    }

    // ---- Markdown ----

    public static String markdown(Identity id, TestCompletionReport c, ExecutionReport e) {
        var s = e.summary();
        StringBuilder md = new StringBuilder("# Test report: ").append(id.project()).append("\n\n");
        md.append("| | |\n|---|---|\n");
        md.append("| Generated | ").append(TIME.format(id.generatedAt())).append(" |\n");
        md.append("| Test period | ").append(period(s.firstResult(), s.lastResult())).append(" |\n");
        md.append("| Builds | ").append(s.builds().isEmpty() ? "None recorded" : cell(String.join(", ", s.builds()))).append(" |\n");
        md.append("| Environments | ").append(s.environments().isEmpty() ? "None recorded" : cell(String.join(", ", s.environments()))).append(" |\n\n");

        md.append("## 1. Summary\n\n").append(exitSentence(c)).append("\n\n**Recommendation: ").append(verdict(e.readiness().verdict())).append(".**\n\n");
        e.readiness().reasons().forEach(r -> md.append("- ").append(r).append('\n'));
        md.append("\nThe release decision belongs to the stakeholders; this report gives them the facts.\n\n");

        md.append("## 2. Results\n\n| Tests | Executed | Passed | Failed | Blocked | Not run | Pass rate | Run time |\n|---|---|---|---|---|---|---|---|\n| ")
            .append(s.total()).append(" | ").append(s.executed()).append(pctText(s.executionRatePct())).append(" | ").append(s.passed()).append(" | ")
            .append(s.failed()).append(" | ").append(s.blocked()).append(" | ").append(s.notRun()).append(" | ")
            .append(s.passRatePct() == null ? "-" : s.passRatePct() + "%").append(" | ")
            .append(s.durationMs() == null ? "-" : ExecutionReport.duration(s.durationMs())).append(" |\n\n");

        md.append("## 3. Exit criteria\n\n| Criterion | Target | Actual | Result |\n|---|---|---|---|\n");
        c.criteria().forEach(r -> criterionRow(md, r));
        e.defectChecks().forEach(r -> criterionRow(md, r));

        md.append("\n## 4. Results by requirement\n\n| Requirement | Risk | Verdict | Tests | Passed | Failed | Blocked | Not run | Open defects |\n|---|---|---|---|---|---|---|---|---|\n");
        e.requirements().forEach(r -> md.append("| ").append(r.code()).append(' ').append(cell(r.title())).append(" | ").append(ExecutionReport.words(r.priority()))
            .append(" | ").append(requirementVerdict(r)).append(" | ").append(r.tests()).append(" | ").append(r.passed()).append(" | ").append(r.failed())
            .append(" | ").append(r.blocked()).append(" | ").append(r.notRun()).append(" | ").append(r.defects().isEmpty() ? "-" : String.join(", ", r.defects())).append(" |\n"));

        md.append("\n## 5. Results by group\n");
        e.breakdowns().forEach((name, groups) -> {
            if (groups.isEmpty()) {
                return;
            }
            md.append("\n### ").append(name).append("\n\n| ").append(name).append(" | Tests | Passed | Failed | Blocked | Not run | Pass rate |\n|---|---|---|---|---|---|---|\n");
            groups.forEach(g -> md.append("| ").append(cell(g.name())).append(" | ").append(g.total()).append(" | ").append(g.passed()).append(" | ").append(g.failed())
                .append(" | ").append(g.blocked()).append(" | ").append(g.notRun()).append(" | ").append(g.passRatePct() == null ? "-" : g.passRatePct() + "%").append(" |\n"));
        });

        md.append("\n## 6. Failures\n\n");
        if (e.failures().isEmpty()) {
            md.append("No test fails.\n");
        } else {
            md.append("| Test | Risk | Actual result | Defects | Notes |\n|---|---|---|---|---|\n");
            e.failures().forEach(f -> md.append("| ").append(f.code()).append(' ').append(cell(f.title())).append(" | ").append(ExecutionReport.words(f.priority()))
                .append(" | ").append(cell(f.actualResult())).append(" | ").append(f.defects().isEmpty() ? "-" : String.join(", ", f.defects())).append(" | ")
                .append(String.join("; ", failureNotes(f))).append(" |\n"));
        }

        md.append("\n## 7. Impediments\n\n");
        if (e.impediments().isEmpty()) {
            md.append("No test is blocked.\n");
        }
        e.impediments().forEach(i -> md.append("- ").append(i.code()).append(' ').append(i.title()).append(" (").append(ExecutionReport.words(i.priority()))
            .append(" risk) is blocked: ").append(i.reason()).append('\n'));

        md.append("\n## 8. Defects\n\n");
        var d = e.defects();
        if (d.total() == 0) {
            md.append("No defects reported.\n");
        } else {
            md.append("Unresolved by severity: ");
            List<String> sev = new ArrayList<>();
            d.unresolvedBySeverity().forEach((k, v) -> sev.add(ExecutionReport.words(k) + " " + v));
            md.append(String.join(", ", sev)).append(".\n\n");
            md.append("### Defects not fixed\n\n");
            defectTable(md, d.notFixed(), false);
            md.append("\n### Fixed, waiting for confirmation testing\n\n");
            defectTable(md, d.awaitingConfirmation(), true);
        }

        md.append("\n## 9. Stability\n\n### Trend by build\n\n");
        if (e.trend().isEmpty()) {
            md.append("No results recorded yet.\n");
        } else {
            md.append("| Build | Started | Passed | Failed | Blocked | Not run | Pass rate |\n|---|---|---|---|---|---|---|\n");
            e.trend().forEach(b -> md.append("| ").append(cell(b.build())).append(" | ").append(TIME.format(b.at())).append(" | ").append(b.passed()).append(" | ")
                .append(b.failed()).append(" | ").append(b.blocked()).append(" | ").append(b.notRun()).append(" | ")
                .append(b.passRatePct() == null ? "-" : b.passRatePct() + "%").append(" |\n"));
        }
        md.append("\n### Flaky tests\n\n");
        if (e.flaky().isEmpty()) {
            md.append("None found in the last ").append(ExecutionReport.FLAKY_WINDOW).append(" results of each test.\n");
        }
        e.flaky().forEach(f -> md.append("- ").append(f.code()).append(' ').append(f.title()).append(": ").append(flakyText(f)).append('\n'));
        if (!e.slowest().isEmpty()) {
            md.append("\n### Slowest tests\n\n");
            e.slowest().forEach(t -> md.append("- ").append(t.code()).append(' ').append(t.title()).append(": ").append(ExecutionReport.duration(t.durationMs())).append('\n'));
        }

        md.append("\n## 10. Coverage\n\n- Requirements: ").append(c.coverage().requirements().covered()).append(" of ").append(c.coverage().requirements().total())
            .append("\n- Coverage items: ").append(c.coverage().items().covered()).append(" of ").append(c.coverage().items().total()).append('\n');
        c.coverage().techniques().forEach(t -> t.measures().forEach(m ->
            md.append("- ").append(t.technique().label()).append(", ").append(m.label()).append(": ").append(m.covered()).append(" of ").append(m.total()).append('\n')));

        md.append("\n## 11. Metrics\n\n| Group | Metric | Value |\n|---|---|---|\n");
        e.metrics().forEach(m -> md.append("| ").append(m.group()).append(" | ").append(m.name()).append(" | ").append(cell(m.value())).append(" |\n"));

        md.append("\n## 12. Residual risks\n\n");
        if (c.residualRisks().isEmpty()) {
            md.append("None found.\n");
        }
        c.residualRisks().forEach(r -> md.append("- ").append(r).append('\n'));

        md.append("\n## 13. Deviations from the test plan\n\n");
        deviations(c, e).forEach(d -> md.append("- ").append(d).append('\n'));

        md.append("\n## 14. Lessons learned\n\nFor the test manager to fill in before the report is shared: what helped, what got in the way, and what to change next time.\n");
        return md.toString();
    }

    /**
     * Where testing departed from the plan (CTFL 5.3.2): planned tests not executed and scope left without tests, counted here;
     * schedule and effort are not recorded in TestLoom, so the test manager adds them.
     */
    static List<String> deviations(TestCompletionReport c, ExecutionReport e) {
        var s = e.summary();
        List<String> lines = new ArrayList<>();
        int skipped = s.notRun() + s.blocked();
        if (skipped > 0) {
            lines.add(skipped + " of " + s.total() + " planned tests were not executed (" + s.notRun() + " not run, " + s.blocked() + " blocked).");
        }
        int untested = c.coverage().requirements().total() - c.coverage().requirements().covered();
        if (untested > 0) {
            lines.add(untested + (untested == 1 ? " approved requirement has" : " approved requirements have") + " no test.");
        }
        int uncovered = c.coverage().items().total() - c.coverage().items().covered();
        if (uncovered > 0) {
            lines.add(uncovered + (uncovered == 1 ? " coverage item is" : " coverage items are") + " not covered by any test.");
        }
        if (lines.isEmpty()) {
            lines.add("Every planned test was executed and every approved requirement has a test.");
        }
        lines.add("Schedule and effort are not recorded in TestLoom: the test manager adds any difference from the planned dates and effort.");
        return lines;
    }

    private static void criterionRow(StringBuilder md, CriterionResult r) {
        md.append("| ").append(r.name()).append(" | ").append(r.target()).append(" | ").append(r.actual()).append(" | ").append(r.met() ? "Met" : "Not met").append(" |\n");
    }

    private static void defectTable(StringBuilder md, List<DefectLine> lines, boolean confirmation) {
        if (lines.isEmpty()) {
            md.append("None.\n");
            return;
        }
        md.append(confirmation ? "| Defect | Severity | Test case | Re-test |\n|---|---|---|---|\n" : "| Defect | Severity | Priority | Status | Test case |\n|---|---|---|---|---|\n");
        lines.forEach(l -> {
            md.append("| ").append(l.code()).append(' ').append(cell(l.title())).append(" | ").append(ExecutionReport.words(l.severity())).append(" | ");
            if (confirmation) {
                md.append(l.testCaseCode() == null ? "-" : l.testCaseCode()).append(" | ").append(confirmationText(l)).append(" |\n");
            } else {
                md.append(ExecutionReport.words(l.priority())).append(" | ").append(ExecutionReport.words(l.status())).append(" | ")
                    .append(l.testCaseCode() == null ? "-" : l.testCaseCode()).append(" |\n");
            }
        });
    }

    // ---- HTML ----

    public static String html(Identity id, TestCompletionReport c, ExecutionReport e) {
        var s = e.summary();
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            .append("<title>Test report: ").append(esc(id.project())).append("</title><style>").append(CSS).append("</style></head><body><main>");
        h.append("<header><p class=\"eyebrow\">Test report</p><h1>").append(esc(id.project())).append("</h1>");
        if (!id.description().isBlank()) {
            h.append("<p class=\"lede\">").append(esc(id.description())).append("</p>");
        }
        h.append("<dl class=\"meta\">");
        meta(h, "Generated", TIME.format(id.generatedAt()));
        meta(h, "Test period", period(s.firstResult(), s.lastResult()));
        meta(h, "Builds", s.builds().isEmpty() ? "None recorded" : String.join(", ", s.builds()));
        meta(h, "Environments", s.environments().isEmpty() ? "None recorded" : String.join(", ", s.environments()));
        h.append("</dl></header>");

        String tone = switch (e.readiness().verdict()) {
            case READY -> "ok";
            case READY_WITH_RISKS -> "warn";
            case NOT_READY -> "bad";
        };
        h.append("<section class=\"verdict ").append(tone).append("\"><h2>").append(verdict(e.readiness().verdict())).append("</h2><ul>");
        e.readiness().reasons().forEach(r -> h.append("<li>").append(esc(symbols(r))).append("</li>"));
        h.append("</ul><p>").append(exitSentence(c)).append("</p><p class=\"soft\">The release decision belongs to the stakeholders; this report gives them the facts.</p></section>");

        h.append("<section class=\"tiles\">");
        tile(h, "Executed", s.executed() + " of " + s.total(), s.executionRatePct() == null ? "" : s.executionRatePct() + "%", "");
        tile(h, "Pass rate", s.passRatePct() == null ? "-" : s.passRatePct() + "%", s.passed() + " passed", s.passRatePct() != null && s.passRatePct() < 100 ? "warn" : "ok");
        tile(h, "Failed", String.valueOf(s.failed()), s.regressions() == 0 ? "" : s.regressions() + (s.regressions() == 1 ? " regression" : " regressions"), s.failed() > 0 ? "bad" : "");
        tile(h, "Blocked", String.valueOf(s.blocked()), "", s.blocked() > 0 ? "warn" : "");
        tile(h, "Unresolved defects", String.valueOf(s.unresolvedDefects()), "", s.unresolvedDefects() > 0 ? "bad" : "");
        tile(h, "Flaky", String.valueOf(s.flakyTests()), "", s.flakyTests() > 0 ? "warn" : "");
        h.append("</section>");

        h.append("<section><h2>Results</h2>");
        bar(h, s.passed(), s.failed(), s.blocked(), s.notRun());
        h.append("<p class=\"legend\"><span class=\"k pass\"></span>Passed ").append(s.passed()).append("<span class=\"k fail\"></span>Failed ").append(s.failed())
            .append("<span class=\"k block\"></span>Blocked ").append(s.blocked()).append("<span class=\"k none\"></span>Not run ").append(s.notRun())
            .append(s.durationMs() == null ? "" : " &middot; run time " + ExecutionReport.duration(s.durationMs())).append("</p></section>");

        h.append("<section><h2>Exit criteria</h2><table><thead><tr><th>Criterion</th><th>Target</th><th>Actual</th><th>Result</th></tr></thead><tbody>");
        c.criteria().forEach(r -> criterionHtml(h, r));
        e.defectChecks().forEach(r -> criterionHtml(h, r));
        h.append("</tbody></table></section>");

        h.append("<section><h2>Results by requirement</h2><table><thead><tr><th>Requirement</th><th>Risk</th><th>Verdict</th><th>Results</th><th>Open defects</th></tr></thead><tbody>");
        e.requirements().forEach(r -> {
            h.append("<tr><td><code>").append(esc(r.code())).append("</code> ").append(esc(r.title())).append("</td><td>").append(ExecutionReport.words(r.priority()))
                .append("</td><td><span class=\"badge ").append(requirementTone(r)).append("\">").append(requirementVerdict(r)).append("</span></td><td>");
            if (r.tests() > 0) {
                bar(h, r.passed(), r.failed(), r.blocked(), r.notRun());
            }
            h.append("</td><td>").append(r.defects().isEmpty() ? "-" : esc(String.join(", ", r.defects()))).append("</td></tr>");
        });
        h.append("</tbody></table></section>");

        h.append("<section><h2>Results by group</h2><div class=\"groups\">");
        e.breakdowns().forEach((name, groups) -> {
            if (groups.isEmpty()) {
                return;
            }
            h.append("<div><h3>").append(esc(name)).append("</h3><table><tbody>");
            for (Group g : groups) {
                h.append("<tr><td>").append(esc(g.name())).append("</td><td class=\"num\">").append(g.passed()).append("/").append(g.total()).append("</td><td class=\"w\">");
                bar(h, g.passed(), g.failed(), g.blocked(), g.notRun());
                h.append("</td></tr>");
            }
            h.append("</tbody></table></div>");
        });
        h.append("</div></section>");

        h.append("<section><h2>Failures</h2>");
        if (e.failures().isEmpty()) {
            h.append("<p class=\"soft\">No test fails.</p>");
        } else {
            h.append("<table><thead><tr><th>Test</th><th>Risk</th><th>Actual result</th><th>Defects</th><th>Notes</th></tr></thead><tbody>");
            e.failures().forEach(f -> h.append("<tr><td><code>").append(esc(f.code())).append("</code> ").append(esc(f.title())).append("</td><td>")
                .append(ExecutionReport.words(f.priority())).append("</td><td>").append(esc(f.actualResult())).append("</td><td>")
                .append(f.defects().isEmpty() ? "-" : esc(String.join(", ", f.defects()))).append("</td><td>").append(esc(String.join("; ", failureNotes(f)))).append("</td></tr>"));
            h.append("</tbody></table>");
        }
        h.append("</section>");

        if (!e.impediments().isEmpty()) {
            h.append("<section><h2>Impediments</h2><ul>");
            e.impediments().forEach(i -> h.append("<li><code>").append(esc(i.code())).append("</code> ").append(esc(i.title())).append(": ").append(esc(i.reason())).append("</li>"));
            h.append("</ul></section>");
        }

        h.append("<section><h2>Defects</h2>");
        var d = e.defects();
        if (d.total() == 0) {
            h.append("<p class=\"soft\">No defects reported.</p>");
        } else {
            h.append("<p class=\"legend\">Unresolved: ");
            List<String> sev = new ArrayList<>();
            for (Map.Entry<DefectSeverity, Integer> en : d.unresolvedBySeverity().entrySet()) {
                sev.add(ExecutionReport.words(en.getKey()) + " " + en.getValue());
            }
            h.append(esc(String.join(" · ", sev))).append("</p>");
            defectHtml(h, "Not fixed", d.notFixed(), false);
            defectHtml(h, "Fixed, waiting for confirmation testing", d.awaitingConfirmation(), true);
        }
        h.append("</section>");

        h.append("<section><h2>Stability</h2>");
        if (!e.trend().isEmpty()) {
            h.append("<h3>Trend by build</h3><table><tbody>");
            for (BuildResult b : e.trend()) {
                h.append("<tr><td>").append(esc(b.build())).append("</td><td class=\"num\">").append(b.passRatePct() == null ? "-" : b.passRatePct() + "%")
                    .append("</td><td class=\"w\">");
                bar(h, b.passed(), b.failed(), b.blocked(), b.notRun());
                h.append("</td></tr>");
            }
            h.append("</tbody></table>");
        }
        h.append("<h3>Flaky tests</h3>");
        if (e.flaky().isEmpty()) {
            h.append("<p class=\"soft\">None found in the last ").append(ExecutionReport.FLAKY_WINDOW).append(" results of each test.</p>");
        } else {
            h.append("<ul>");
            e.flaky().forEach(f -> h.append("<li><code>").append(esc(f.code())).append("</code> ").append(esc(f.title())).append(": ").append(esc(flakyText(f))).append("</li>"));
            h.append("</ul>");
        }
        if (!e.slowest().isEmpty()) {
            h.append("<h3>Slowest tests</h3><ul>");
            e.slowest().forEach(t -> h.append("<li><code>").append(esc(t.code())).append("</code> ").append(esc(t.title())).append(": ")
                .append(ExecutionReport.duration(t.durationMs())).append("</li>"));
            h.append("</ul>");
        }
        h.append("</section>");

        h.append("<section><h2>Coverage</h2><table><tbody>");
        coverageRow(h, "Requirements", c.coverage().requirements().covered(), c.coverage().requirements().total());
        coverageRow(h, "Coverage items", c.coverage().items().covered(), c.coverage().items().total());
        c.coverage().techniques().forEach(t -> t.measures().forEach(m -> coverageRow(h, t.technique().label() + ": " + m.label(), m.covered(), m.total())));
        h.append("</tbody></table></section>");

        h.append("<section><h2>Metrics</h2><table><thead><tr><th>Group</th><th>Metric</th><th>Value</th></tr></thead><tbody>");
        for (Metric m : e.metrics()) {
            h.append("<tr><td>").append(esc(m.group())).append("</td><td>").append(esc(m.name())).append("</td><td>").append(esc(m.value())).append("</td></tr>");
        }
        h.append("</tbody></table></section>");

        h.append("<section><h2>Residual risks</h2>");
        if (c.residualRisks().isEmpty()) {
            h.append("<p class=\"soft\">None found.</p>");
        } else {
            h.append("<ul>");
            c.residualRisks().forEach(r -> h.append("<li>").append(esc(r)).append("</li>"));
            h.append("</ul>");
        }
        h.append("</section><section><h2>Deviations from the test plan</h2><ul>");
        deviations(c, e).forEach(d -> h.append("<li>").append(esc(d)).append("</li>"));
        h.append("</ul></section><section><h2>Lessons learned</h2><p class=\"soft\">For the test manager to fill in before the report is shared.</p></section>");
        h.append("<footer>Every figure is counted from recorded results, coverage links and defect reports. Nothing is estimated.</footer></main></body></html>\n");
        return h.toString();
    }

    private static void meta(StringBuilder h, String k, String v) {
        h.append("<div><dt>").append(esc(k)).append("</dt><dd>").append(esc(v)).append("</dd></div>");
    }

    private static void tile(StringBuilder h, String label, String value, String note, String tone) {
        h.append("<div class=\"tile ").append(tone).append("\"><span>").append(esc(label)).append("</span><strong>").append(esc(value)).append("</strong>");
        if (!note.isBlank()) {
            h.append("<em>").append(esc(note)).append("</em>");
        }
        h.append("</div>");
    }

    private static void bar(StringBuilder h, int passed, int failed, int blocked, int notRun) {
        int total = passed + failed + blocked + notRun;
        h.append("<div class=\"bar\" role=\"img\" aria-label=\"").append(passed).append(" passed, ").append(failed).append(" failed, ").append(blocked)
            .append(" blocked, ").append(notRun).append(" not run\">");
        if (total > 0) {
            seg(h, "pass", passed, total);
            seg(h, "fail", failed, total);
            seg(h, "block", blocked, total);
            seg(h, "none", notRun, total);
        }
        h.append("</div>");
    }

    private static void seg(StringBuilder h, String cls, int n, int total) {
        if (n > 0) {
            h.append("<i class=\"").append(cls).append("\" style=\"width:").append(String.format(java.util.Locale.ROOT, "%.2f", n * 100.0 / total)).append("%\"></i>");
        }
    }

    private static void criterionHtml(StringBuilder h, CriterionResult r) {
        h.append("<tr><td>").append(esc(r.name())).append("</td><td>").append(esc(symbols(r.target()))).append("</td><td>").append(esc(r.actual()))
            .append("</td><td><span class=\"badge ").append(r.met() ? "ok" : "bad").append("\">").append(r.met() ? "Met" : "Not met").append("</span></td></tr>");
    }

    private static void defectHtml(StringBuilder h, String title, List<DefectLine> lines, boolean confirmation) {
        h.append("<h3>").append(esc(title)).append("</h3>");
        if (lines.isEmpty()) {
            h.append("<p class=\"soft\">None.</p>");
            return;
        }
        h.append("<table><thead><tr><th>Defect</th><th>Severity</th><th>").append(confirmation ? "Re-test" : "Status").append("</th><th>Test case</th></tr></thead><tbody>");
        lines.forEach(l -> h.append("<tr><td><code>").append(esc(l.code())).append("</code> ").append(esc(l.title())).append("</td><td>")
            .append(ExecutionReport.words(l.severity())).append("</td><td>").append(confirmation ? confirmationText(l) : ExecutionReport.words(l.status()))
            .append("</td><td>").append(l.testCaseCode() == null ? "-" : esc(l.testCaseCode())).append("</td></tr>"));
        h.append("</tbody></table>");
    }

    private static void coverageRow(StringBuilder h, String label, int covered, int total) {
        h.append("<tr><td>").append(esc(label)).append("</td><td class=\"num\">").append(covered).append(" of ").append(total).append("</td><td class=\"w\"><div class=\"bar\">");
        if (total > 0) {
            seg(h, "pass", covered, total);
            seg(h, "none", total - covered, total);
        }
        h.append("</div></td></tr>");
    }

    // ---- shared wording ----

    static String exitSentence(TestCompletionReport c) {
        long unmet = c.criteria().stream().filter(r -> !r.met()).count();
        return c.exitCriteriaMet() ? "All exit criteria are met."
            : "Exit criteria are not met: " + unmet + " of " + c.criteria().size() + " fall short.";
    }

    static String verdict(ExecutionReport.Verdict v) {
        return switch (v) {
            case READY -> "Ready to release";
            case READY_WITH_RISKS -> "Ready only if the stakeholders accept the risks below";
            case NOT_READY -> "Not ready to release";
        };
    }

    static String requirementVerdict(RequirementResult r) {
        return switch (r.verdict()) {
            case PASSED -> "Passed";
            case FAILED -> "Failed";
            case BLOCKED -> "Blocked";
            case IN_PROGRESS -> "In progress";
            case NOT_RUN -> "Not run";
            case NOT_COVERED -> "No test";
        };
    }

    private static String requirementTone(RequirementResult r) {
        return switch (r.verdict()) {
            case PASSED -> "ok";
            case FAILED, NOT_COVERED -> "bad";
            default -> "warn";
        };
    }

    static List<String> failureNotes(ExecutionReport.Failure f) {
        List<String> notes = new ArrayList<>();
        if (f.regression()) {
            notes.add("Regression: passed in an earlier run");
        }
        if (f.needsTriage()) {
            notes.add("No defect logged yet");
        }
        return notes;
    }

    static String flakyText(ExecutionReport.Flaky f) {
        List<String> parts = new ArrayList<>();
        if (f.flips() > 0) {
            parts.add(f.flips() + " pass/fail flips in its last " + f.recent().size() + " results ("
                + String.join(" ", f.recent().stream().map(s -> s == ExecutionStatus.PASSED ? "P" : "F").toList()) + ")");
        }
        if (f.passedOnRetry()) {
            parts.add("passed only on a retry");
        }
        return String.join(", ", parts);
    }

    static String confirmationText(DefectLine l) {
        return switch (l.confirmation()) {
            case CONFIRMED -> "Passed, can be closed";
            case FAILED_AGAIN -> "Failed again, reopen";
            case NOT_RETESTED -> "Not re-tested yet";
        };
    }

    private static String period(Instant first, Instant last) {
        if (first == null) {
            return "No results recorded yet";
        }
        return TIME.format(first) + " to " + TIME.format(last);
    }

    private static String pctText(Integer p) {
        return p == null ? "" : " (" + p + "%)";
    }

    private static String symbols(String target) {
        return target.replace(">=", "≥").replace("<=", "≤");
    }

    static String cell(String s) {
        return s == null ? "" : s.replace("|", "\\|").replace("\r", "").replace("\n", " ");
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(ch);
            }
        }
        return out.toString();
    }

    private static final String CSS = """
        :root{--ink:#18181b;--soft:#52525b;--line:#e4e4e7;--bg:#fafafa;--card:#fff;--brand:#1d4ed8;--ok:#15803d;--warn:#b45309;--bad:#b91c1c;--none:#d4d4d8}
        *{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:14px/1.5 system-ui,-apple-system,"Segoe UI",sans-serif}
        main{max-width:1040px;margin:0 auto;padding:40px 24px}h1{font-size:28px;margin:4px 0 8px;letter-spacing:-.01em}h2{font-size:18px;margin:0 0 12px}
        h3{font-size:14px;margin:16px 0 8px;color:var(--soft)}.eyebrow{margin:0;color:var(--brand);font-weight:600;text-transform:uppercase;font-size:12px;letter-spacing:.06em}
        .lede{color:var(--soft);margin:0 0 16px}.soft{color:var(--soft)}section{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:20px;margin:16px 0;break-inside:avoid}
        .meta{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:8px 24px;margin:0}.meta dt{color:var(--soft);font-size:12px}.meta dd{margin:0;font-weight:500}
        .verdict{border-left:4px solid var(--brand)}.verdict.ok{border-left-color:var(--ok)}.verdict.warn{border-left-color:var(--warn)}.verdict.bad{border-left-color:var(--bad)}
        .verdict ul{margin:0 0 8px;padding-left:20px}.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:12px;background:none;border:0;padding:0}
        .tile{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:14px;display:flex;flex-direction:column;gap:2px}.tile span{color:var(--soft);font-size:12px}
        .tile strong{font-size:24px;font-variant-numeric:tabular-nums}.tile em{font-style:normal;color:var(--soft);font-size:12px}.tile.ok strong{color:var(--ok)}.tile.warn strong{color:var(--warn)}.tile.bad strong{color:var(--bad)}
        table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:8px 10px;border-bottom:1px solid var(--line);vertical-align:top}th{font-size:12px;color:var(--soft);font-weight:600}
        td.num{text-align:right;white-space:nowrap;font-variant-numeric:tabular-nums;width:1%}td.w{width:40%}code{font:12px ui-monospace,SFMono-Regular,Menlo,monospace;color:var(--brand)}
        .bar{display:flex;height:10px;border-radius:5px;overflow:hidden;background:var(--line);min-width:80px}.bar i{display:block;height:100%}
        .pass{background:var(--ok)}.fail{background:var(--bad)}.block{background:var(--warn)}.none{background:var(--none)}
        .legend{color:var(--soft);margin:10px 0 0}.legend .k{display:inline-block;width:10px;height:10px;border-radius:2px;margin:0 6px 0 14px;vertical-align:-1px}.legend .k:first-child{margin-left:0}
        .badge{display:inline-block;padding:1px 8px;border-radius:999px;font-size:12px;font-weight:600}.badge.ok{background:#dcfce7;color:var(--ok)}.badge.warn{background:#fef3c7;color:var(--warn)}.badge.bad{background:#fee2e2;color:var(--bad)}
        .groups{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:0 24px}footer{color:var(--soft);font-size:12px;text-align:center;margin-top:24px}
        @media print{body{background:#fff}main{padding:0}section{border-color:#ccc}}
        """;
}
