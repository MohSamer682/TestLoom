package io.testloom.core.report;

import io.testloom.core.model.DefectSeverity;
import io.testloom.core.model.DefectStatus;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.core.model.Priority;
import io.testloom.core.model.Technique;
import io.testloom.core.model.TestLevel;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The execution side of test reporting (ISTQB CTFL v4.0 sections 5.3.1, 5.3.2 and 5.5): progress and quality metrics,
 * results broken down by risk, suite, level, technique and feature, results per requirement, failures with their
 * defects, regressions and flaky tests found in the test log, the trend across builds, and defects not fixed.
 * It sits next to the {@link TestCompletionReport}, which keeps the exit criteria. Every figure is counted from
 * stored results; nothing is estimated.
 */
public record ExecutionReport(
    Summary summary,
    Readiness readiness,
    List<CriterionResult> defectChecks,
    Map<String, List<Group>> breakdowns,
    List<RequirementResult> requirements,
    List<Failure> failures,
    List<Impediment> impediments,
    List<BuildResult> trend,
    List<Flaky> flaky,
    List<Timing> slowest,
    DefectSummary defects,
    List<Metric> metrics) {

    // ---- inputs ----

    public record CaseInfo(String code, String title, String suite, TestLevel level, Technique technique, Priority priority,
                           List<String> requirementCodes, ExecutionStatus status, String actualResult, Instant executedAt) {
    }

    public record RequirementInfo(String code, String title, String feature, Priority priority) {
    }

    public record ExecutionInfo(String testCaseCode, ExecutionStatus status, Long durationMs, int attempts, boolean flaky, String build,
                                String environment, boolean imported, Instant executedAt) {
    }

    public record DefectInfo(String code, String title, String testCaseCode, DefectSeverity severity, Priority priority, DefectStatus status,
                             Instant updatedAt) {
    }

    // ---- output ----

    public record Summary(int total, int executed, int passed, int failed, int blocked, int notRun, Integer executionRatePct,
                          Integer passRatePct, Long durationMs, int unresolvedDefects, int flakyTests, int regressions,
                          List<String> builds, List<String> environments, Instant firstResult, Instant lastResult) {
    }

    public enum Verdict {
        READY, READY_WITH_RISKS, NOT_READY
    }

    /** A recommendation for the stakeholders, who make the release decision (CTFL 5.3.2: evaluation against the plan). */
    public record Readiness(Verdict verdict, List<String> reasons) {
    }

    public record Group(String name, int total, int passed, int failed, int blocked, int notRun, Integer passRatePct) {
    }

    public enum RequirementVerdict {
        PASSED, FAILED, BLOCKED, IN_PROGRESS, NOT_RUN, NOT_COVERED
    }

    public record RequirementResult(String code, String title, String feature, Priority priority, RequirementVerdict verdict, int tests,
                                    int passed, int failed, int blocked, int notRun, List<String> defects) {
    }

    /** A failed test. regression: it passed in an earlier run. needsTriage: no defect has been logged for it yet. */
    public record Failure(String code, String title, Priority priority, String suite, String actualResult, List<String> defects,
                          boolean regression, boolean needsTriage) {
    }

    public record Impediment(String code, String title, Priority priority, String reason) {
    }

    public record BuildResult(String build, Instant at, int passed, int failed, int blocked, int notRun, Integer passRatePct) {
    }

    /** A test whose result flips between pass and fail with no change recorded in between, or that passed only on a retry. */
    public record Flaky(String code, String title, int flips, boolean passedOnRetry, List<ExecutionStatus> recent) {
    }

    public record Timing(String code, String title, long durationMs) {
    }

    public enum Confirmation {
        CONFIRMED, FAILED_AGAIN, NOT_RETESTED
    }

    public record DefectLine(String code, String title, String testCaseCode, DefectSeverity severity, Priority priority, DefectStatus status,
                             Confirmation confirmation) {
    }

    public record DefectSummary(int total, Map<DefectSeverity, Integer> unresolvedBySeverity, Map<DefectStatus, Integer> byStatus,
                                List<DefectLine> notFixed, List<DefectLine> awaitingConfirmation) {
    }

    public record Metric(String group, String name, String value) {
    }

    static final int TREND_BUILDS = 10;
    static final int FLAKY_WINDOW = 10;

    public static ExecutionReport build(List<CaseInfo> cases, List<RequirementInfo> requirements, List<ExecutionInfo> log,
                                        List<DefectInfo> defectList, TestCompletionReport completion) {
        Map<String, CaseInfo> byCode = cases.stream().collect(Collectors.toMap(CaseInfo::code, Function.identity(), (a, b) -> a, LinkedHashMap::new));
        List<ExecutionInfo> history = log.stream().filter(e -> byCode.containsKey(e.testCaseCode()))
            .sorted(Comparator.comparing(ExecutionInfo::executedAt)).toList();
        Map<String, List<ExecutionInfo>> runsOf = new HashMap<>();
        history.forEach(e -> runsOf.computeIfAbsent(e.testCaseCode(), k -> new ArrayList<>()).add(e));

        Map<String, List<DefectInfo>> defectsOf = new HashMap<>();
        defectList.stream().filter(d -> d.testCaseCode() != null).forEach(d -> defectsOf.computeIfAbsent(d.testCaseCode(), k -> new ArrayList<>()).add(d));

        // ---- regressions and flaky tests, read from the test log ----
        List<Flaky> flaky = new ArrayList<>();
        Set<String> regressions = new java.util.HashSet<>();
        for (CaseInfo c : cases) {
            List<ExecutionStatus> ran = runsOf.getOrDefault(c.code(), List.of()).stream().map(ExecutionInfo::status)
                .filter(s -> s == ExecutionStatus.PASSED || s == ExecutionStatus.FAILED).toList();
            List<ExecutionStatus> recent = ran.subList(Math.max(0, ran.size() - FLAKY_WINDOW), ran.size());
            int flips = 0;
            for (int i = 1; i < recent.size(); i++) {
                if (recent.get(i) != recent.get(i - 1)) {
                    flips++;
                }
            }
            boolean retry = runsOf.getOrDefault(c.code(), List.of()).stream().anyMatch(ExecutionInfo::flaky);
            // One flip is a fix or a regression. Two or more inside the window, with nothing else to explain them, is flakiness.
            if (flips >= 2 || retry) {
                flaky.add(new Flaky(c.code(), c.title(), flips, retry, List.copyOf(recent)));
            }
            if (c.status() == ExecutionStatus.FAILED && ran.size() >= 2 && ran.get(ran.size() - 1) == ExecutionStatus.FAILED
                    && ran.subList(0, ran.size() - 1).contains(ExecutionStatus.PASSED)) {
                regressions.add(c.code());
            }
        }

        // ---- summary ----
        Map<ExecutionStatus, Integer> counts = count(cases);
        int total = cases.size();
        int passed = counts.get(ExecutionStatus.PASSED);
        // A blocked test could not run, so it does not count as executed (CTFL 5.3.1 test progress).
        int executed = passed + counts.get(ExecutionStatus.FAILED);
        Long duration = null;
        for (CaseInfo c : cases) {
            List<ExecutionInfo> runs = runsOf.getOrDefault(c.code(), List.of());
            Long last = runs.isEmpty() ? null : runs.getLast().durationMs();
            if (last != null) {
                duration = (duration == null ? 0 : duration) + last;
            }
        }
        List<String> builds = history.stream().map(ExecutionInfo::build).filter(Objects::nonNull).distinct().toList();
        List<String> environments = history.stream().map(ExecutionInfo::environment).filter(Objects::nonNull).distinct().toList();
        List<DefectInfo> unresolved = defectList.stream().filter(d -> d.status().unresolved()).toList();
        Summary summary = new Summary(total, executed, passed, counts.get(ExecutionStatus.FAILED), counts.get(ExecutionStatus.BLOCKED),
            counts.get(ExecutionStatus.NOT_RUN), pct(executed, total), pct(passed, executed), duration, unresolved.size(), flaky.size(),
            regressions.size(), builds, environments, history.isEmpty() ? null : history.getFirst().executedAt(),
            history.isEmpty() ? null : history.getLast().executedAt());

        // ---- breakdowns ----
        Map<String, RequirementInfo> reqs = requirements.stream().collect(Collectors.toMap(RequirementInfo::code, Function.identity(), (a, b) -> a));
        Map<String, List<Group>> breakdowns = new LinkedHashMap<>();
        breakdowns.put("Risk level", groups(cases, c -> words(c.priority()), List.of("High", "Medium", "Low")));
        breakdowns.put("Test suite", groups(cases, CaseInfo::suite, null));
        breakdowns.put("Test level", groups(cases, c -> words(c.level()), null));
        breakdowns.put("Technique", groups(cases, c -> c.technique().label(), null));
        breakdowns.put("Feature", groupsByFeature(cases, reqs));

        // ---- per requirement ----
        List<RequirementResult> requirementResults = requirements.stream().map(r -> {
            List<CaseInfo> linked = cases.stream().filter(c -> c.requirementCodes().contains(r.code())).toList();
            Map<ExecutionStatus, Integer> rc = count(linked);
            List<String> openDefects = linked.stream().flatMap(c -> defectsOf.getOrDefault(c.code(), List.of()).stream())
                .filter(d -> d.status().unresolved()).map(DefectInfo::code).distinct().toList();
            RequirementVerdict verdict = linked.isEmpty() ? RequirementVerdict.NOT_COVERED
                : rc.get(ExecutionStatus.FAILED) > 0 ? RequirementVerdict.FAILED
                : rc.get(ExecutionStatus.BLOCKED) > 0 ? RequirementVerdict.BLOCKED
                : rc.get(ExecutionStatus.PASSED) == linked.size() ? RequirementVerdict.PASSED
                : rc.get(ExecutionStatus.PASSED) > 0 ? RequirementVerdict.IN_PROGRESS : RequirementVerdict.NOT_RUN;
            return new RequirementResult(r.code(), r.title(), r.feature(), r.priority(), verdict, linked.size(), rc.get(ExecutionStatus.PASSED),
                rc.get(ExecutionStatus.FAILED), rc.get(ExecutionStatus.BLOCKED), rc.get(ExecutionStatus.NOT_RUN), openDefects);
        }).toList();

        // ---- failures and impediments ----
        Comparator<CaseInfo> byRisk = Comparator.comparing(CaseInfo::priority).thenComparing(CaseInfo::code);
        List<Failure> failures = cases.stream().filter(c -> c.status() == ExecutionStatus.FAILED).sorted(byRisk).map(c -> {
            List<String> ds = defectsOf.getOrDefault(c.code(), List.of()).stream()
                .filter(d -> d.status() != DefectStatus.REJECTED && d.status() != DefectStatus.DUPLICATE).map(DefectInfo::code).toList();
            return new Failure(c.code(), c.title(), c.priority(), c.suite(), c.actualResult(), ds, regressions.contains(c.code()), ds.isEmpty());
        }).toList();
        List<Impediment> impediments = cases.stream().filter(c -> c.status() == ExecutionStatus.BLOCKED).sorted(byRisk)
            .map(c -> new Impediment(c.code(), c.title(), c.priority(), c.actualResult().isBlank() ? "No reason recorded." : c.actualResult())).toList();

        // ---- trend across builds ----
        Map<String, List<ExecutionInfo>> byBuild = new LinkedHashMap<>();
        history.forEach(e -> byBuild.computeIfAbsent(buildLabel(e), k -> new ArrayList<>()).add(e));
        List<BuildResult> trend = byBuild.entrySet().stream().map(en -> {
            Map<String, ExecutionStatus> last = new LinkedHashMap<>();
            // The latest real result of each test in the build; a later skip does not hide a pass, fail or block.
            en.getValue().forEach(e -> {
                if (e.status() != ExecutionStatus.NOT_RUN || !last.containsKey(e.testCaseCode())) {
                    last.put(e.testCaseCode(), e.status());
                }
            });
            int p = (int) last.values().stream().filter(s -> s == ExecutionStatus.PASSED).count();
            int f = (int) last.values().stream().filter(s -> s == ExecutionStatus.FAILED).count();
            int b = (int) last.values().stream().filter(s -> s == ExecutionStatus.BLOCKED).count();
            int n = (int) last.values().stream().filter(s -> s == ExecutionStatus.NOT_RUN).count();
            return new BuildResult(en.getKey(), en.getValue().getFirst().executedAt(), p, f, b, n, pct(p, p + f + b));
        }).toList();
        trend = trend.subList(Math.max(0, trend.size() - TREND_BUILDS), trend.size());

        // ---- timings ----
        List<Timing> slowest = cases.stream().map(c -> {
            List<ExecutionInfo> runs = runsOf.getOrDefault(c.code(), List.of());
            Long d = runs.isEmpty() ? null : runs.getLast().durationMs();
            return d == null ? null : new Timing(c.code(), c.title(), d);
        }).filter(Objects::nonNull).sorted(Comparator.comparingLong(Timing::durationMs).reversed()).limit(5).toList();

        // ---- defects ----
        Map<DefectSeverity, Integer> bySeverity = new EnumMap<>(DefectSeverity.class);
        for (DefectSeverity s : DefectSeverity.values()) {
            bySeverity.put(s, (int) unresolved.stream().filter(d -> d.severity() == s).count());
        }
        Map<DefectStatus, Integer> byStatus = new EnumMap<>(DefectStatus.class);
        for (DefectStatus s : DefectStatus.values()) {
            byStatus.put(s, (int) defectList.stream().filter(d -> d.status() == s).count());
        }
        Comparator<DefectInfo> bySev = Comparator.comparing(DefectInfo::severity).thenComparing(DefectInfo::code);
        List<DefectLine> notFixed = unresolved.stream().filter(d -> d.status() != DefectStatus.FIXED).sorted(bySev)
            .map(d -> line(d, null)).toList();
        List<DefectLine> awaiting = defectList.stream().filter(d -> d.status() == DefectStatus.FIXED).sorted(bySev)
            .map(d -> line(d, confirmation(d, runsOf.getOrDefault(d.testCaseCode(), List.of())))).toList();
        DefectSummary defectSummary = new DefectSummary(defectList.size(), bySeverity, byStatus, notFixed, awaiting);

        // ---- defect checks and readiness ----
        int critical = bySeverity.get(DefectSeverity.CRITICAL);
        int high = bySeverity.get(DefectSeverity.HIGH);
        long failedAgain = awaiting.stream().filter(d -> d.confirmation() == Confirmation.FAILED_AGAIN).count();
        List<CriterionResult> checks = List.of(
            new CriterionResult("Unresolved critical defects", "<= 0", String.valueOf(critical), critical == 0),
            new CriterionResult("Unresolved high-severity defects", "<= 0", String.valueOf(high), high == 0),
            new CriterionResult("Fixed defects that failed confirmation testing", "<= 0", String.valueOf(failedAgain), failedAgain == 0),
            new CriterionResult("Failed tests without a defect report", "<= 0", String.valueOf(failures.stream().filter(Failure::needsTriage).count()),
                failures.stream().noneMatch(Failure::needsTriage)));
        Readiness readiness = readiness(completion, checks, summary, failures, impediments, awaiting, flaky);

        // ---- metrics (CTFL 5.3.1) ----
        List<Metric> metrics = new ArrayList<>();
        metrics.add(new Metric("Test progress", "Tests executed", executed + " of " + total + percentText(summary.executionRatePct())));
        metrics.add(new Metric("Test progress", "Builds tested", String.valueOf(Math.max(builds.size(), trend.size()))));
        metrics.add(new Metric("Test progress", "Results from CI imports", history.stream().filter(ExecutionInfo::imported).count() + " of " + history.size()));
        metrics.add(new Metric("Product quality", "Pass rate of executed tests", summary.passRatePct() == null ? "No results yet" : summary.passRatePct() + "%"));
        metrics.add(new Metric("Product quality", "Regressions (passed before, fail now)", String.valueOf(regressions.size())));
        metrics.add(new Metric("Product quality", "Flaky tests", String.valueOf(flaky.size())));
        metrics.add(new Metric("Defects", "Defects reported", String.valueOf(defectList.size())));
        metrics.add(new Metric("Defects", "Unresolved defects", String.valueOf(unresolved.size())));
        metrics.add(new Metric("Defects", "Defects per executed test", executed == 0 ? "No results yet" : "%.2f".formatted((double) defectList.size() / executed)));
        long closed = defectList.stream().filter(d -> d.status() == DefectStatus.CLOSED).count();
        long fixable = defectList.stream().filter(d -> d.status() != DefectStatus.REJECTED && d.status() != DefectStatus.DUPLICATE).count();
        metrics.add(new Metric("Defects", "Defects closed", closed + " of " + fixable + percentText(pct((int) closed, (int) fixable))));
        metrics.add(new Metric("Coverage", "Requirement coverage", completion.coverage().requirements().covered() + " of " + completion.coverage().requirements().total()
            + percentText(completion.coverage().requirements().total() == 0 ? null : completion.coverage().requirements().percent())));
        metrics.add(new Metric("Coverage", "Coverage item coverage", completion.coverage().items().covered() + " of " + completion.coverage().items().total()
            + percentText(completion.coverage().items().total() == 0 ? null : completion.coverage().items().percent())));
        metrics.add(new Metric("Coverage", "Requirements with every test passed",
            requirementResults.stream().filter(r -> r.verdict() == RequirementVerdict.PASSED).count() + " of " + requirementResults.size()));
        metrics.add(new Metric("Risk", "Residual risks", String.valueOf(completion.residualRisks().size())));
        if (duration != null) {
            metrics.add(new Metric("Effort", "Run time of the latest results", duration(duration)));
        }

        return new ExecutionReport(summary, readiness, checks, breakdowns, requirementResults, failures, impediments, trend, flaky, slowest,
            defectSummary, metrics);
    }

    private static Readiness readiness(TestCompletionReport completion, List<CriterionResult> checks, Summary s, List<Failure> failures,
                                       List<Impediment> impediments, List<DefectLine> awaiting, List<Flaky> flaky) {
        List<String> blocking = new ArrayList<>();
        completion.criteria().stream().filter(c -> !c.met()).forEach(c -> blocking.add("Exit criterion not met: " + c.name() + " (" + c.actual() + ", target " + c.target() + ")."));
        checks.stream().filter(c -> !c.met() && !c.name().startsWith("Failed tests without")).forEach(c -> blocking.add(c.name() + ": " + c.actual() + "."));
        List<String> risks = new ArrayList<>();
        if (s.failed() > 0) {
            risks.add(s.failed() + (s.failed() == 1 ? " test fails." : " tests fail."));
        }
        long untriaged = failures.stream().filter(Failure::needsTriage).count();
        if (untriaged > 0) {
            risks.add(untriaged + (untriaged == 1 ? " failure has" : " failures have") + " no defect report yet.");
        }
        if (!impediments.isEmpty()) {
            risks.add(impediments.size() + (impediments.size() == 1 ? " test is" : " tests are") + " blocked.");
        }
        if (s.notRun() > 0) {
            risks.add(s.notRun() + (s.notRun() == 1 ? " test has" : " tests have") + " not been run.");
        }
        long notRetested = awaiting.stream().filter(d -> d.confirmation() == Confirmation.NOT_RETESTED).count();
        if (notRetested > 0) {
            risks.add(notRetested + (notRetested == 1 ? " fixed defect waits" : " fixed defects wait") + " for confirmation testing.");
        }
        if (!flaky.isEmpty()) {
            risks.add(flaky.size() == 1 ? "1 test is flaky, so its result is not reliable." : flaky.size() + " tests are flaky, so their results are not reliable.");
        }
        if (!blocking.isEmpty()) {
            List<String> all = new ArrayList<>(blocking);
            all.addAll(risks);
            return new Readiness(Verdict.NOT_READY, all);
        }
        if (!risks.isEmpty() || !completion.residualRisks().isEmpty()) {
            List<String> all = new ArrayList<>(risks);
            if (risks.isEmpty()) {
                all.add("Exit criteria are met, but residual risks remain for the stakeholders to accept.");
            }
            return new Readiness(Verdict.READY_WITH_RISKS, all);
        }
        return new Readiness(Verdict.READY, List.of("Every exit criterion is met, every test passed and no defect is left unresolved."));
    }

    private static Confirmation confirmation(DefectInfo d, List<ExecutionInfo> runs) {
        // The re-test that counts is the latest real result recorded after the fix was reported.
        ExecutionInfo after = null;
        for (ExecutionInfo e : runs) {
            if (!e.executedAt().isBefore(d.updatedAt()) && e.status() != ExecutionStatus.NOT_RUN) {
                after = e;
            }
        }
        if (after == null) {
            return Confirmation.NOT_RETESTED;
        }
        return after.status() == ExecutionStatus.PASSED ? Confirmation.CONFIRMED
            : after.status() == ExecutionStatus.FAILED ? Confirmation.FAILED_AGAIN : Confirmation.NOT_RETESTED;
    }

    private static DefectLine line(DefectInfo d, Confirmation c) {
        return new DefectLine(d.code(), d.title(), d.testCaseCode(), d.severity(), d.priority(), d.status(), c);
    }

    private static Map<ExecutionStatus, Integer> count(List<CaseInfo> cases) {
        Map<ExecutionStatus, Integer> m = new EnumMap<>(ExecutionStatus.class);
        for (ExecutionStatus s : ExecutionStatus.values()) {
            m.put(s, (int) cases.stream().filter(c -> c.status() == s).count());
        }
        return m;
    }

    private static List<Group> groups(List<CaseInfo> cases, Function<CaseInfo, String> key, List<String> order) {
        Map<String, List<CaseInfo>> by = new LinkedHashMap<>();
        if (order != null) {
            order.forEach(o -> by.put(o, new ArrayList<>()));
        }
        cases.forEach(c -> by.computeIfAbsent(key.apply(c), k -> new ArrayList<>()).add(c));
        return by.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(e -> group(e.getKey(), e.getValue())).toList();
    }

    private static List<Group> groupsByFeature(List<CaseInfo> cases, Map<String, RequirementInfo> reqs) {
        Map<String, List<CaseInfo>> by = new LinkedHashMap<>();
        for (CaseInfo c : cases) {
            c.requirementCodes().stream().map(reqs::get).filter(Objects::nonNull).map(r -> r.feature().isBlank() ? "No feature named" : r.feature())
                .distinct().forEach(f -> by.computeIfAbsent(f, k -> new ArrayList<>()).add(c));
        }
        return by.entrySet().stream().map(e -> group(e.getKey(), e.getValue())).toList();
    }

    private static Group group(String name, List<CaseInfo> cases) {
        Map<ExecutionStatus, Integer> c = count(cases);
        int p = c.get(ExecutionStatus.PASSED), f = c.get(ExecutionStatus.FAILED), b = c.get(ExecutionStatus.BLOCKED);
        return new Group(name, cases.size(), p, f, b, c.get(ExecutionStatus.NOT_RUN), pct(p, p + f + b));
    }

    private static String buildLabel(ExecutionInfo e) {
        if (e.build() != null) {
            return e.build();
        }
        return "Manual " + e.executedAt().atZone(ZoneOffset.UTC).toLocalDate();
    }

    /** Whole percentage like the coverage figures: only a complete result shows 100, only an empty one 0. */
    static Integer pct(int part, int whole) {
        if (whole == 0) {
            return null;
        }
        if (part >= whole) {
            return 100;
        }
        if (part <= 0) {
            return 0;
        }
        return Math.min(99, Math.max(1, (int) Math.round(part * 100.0 / whole)));
    }

    private static String percentText(Integer pct) {
        return pct == null ? "" : " (" + pct + "%)";
    }

    static String words(Enum<?> e) {
        String s = e.name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String duration(long ms) {
        if (ms < 1000) {
            return ms + " ms";
        }
        long seconds = Math.round(ms / 1000.0);
        return seconds < 60 ? seconds + " s" : (seconds / 60) + " min " + (seconds % 60) + " s";
    }
}
