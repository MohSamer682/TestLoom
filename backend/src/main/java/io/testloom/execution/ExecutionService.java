package io.testloom.execution;

import io.testloom.common.BadRequestException;
import io.testloom.common.DbTime;
import io.testloom.core.execution.ResultParser;
import io.testloom.core.execution.ResultParser.ParsedResult;
import io.testloom.core.model.ExecutionStatus;
import io.testloom.execution.ExecutionStore.Execution;
import io.testloom.execution.ExecutionStore.Source;
import io.testloom.testcase.TestCaseStore;
import io.testloom.testcase.TestCaseStore.TestCase;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Records results in the test log, by hand or from CI result files, and keeps each test case's latest result in step. */
@Service
public class ExecutionService {

    public record ResultFile(String filename, byte[] content) {
    }

    public record ImportSummary(List<String> formats, int tests, int matched, Map<ExecutionStatus, Integer> results, List<String> unmatched,
                                List<String> rejected, List<String> flaky) {
    }

    private static final int MAX_LISTED = 50;

    private final ExecutionStore executions;
    private final TestCaseStore cases;
    private final TransactionTemplate tx;

    public ExecutionService(ExecutionStore executions, TestCaseStore cases, TransactionTemplate tx) {
        this.executions = executions;
        this.cases = cases;
        this.tx = tx;
    }

    /** A result the tester entered on the Test cases page. */
    public void recordManual(UUID project, TestCase t, String build, String environment) {
        executions.add(project, new Execution(UUID.randomUUID(), t.code(), t.executionStatus(), t.actualResult(), null, 1, false,
            blankToNull(build), blankToNull(environment), Source.MANUAL, t.executedAt() == null ? DbTime.now() : t.executedAt()));
    }

    public ImportSummary importFiles(UUID project, List<ResultFile> files, String build, String environment) {
        if (files.isEmpty()) {
            throw new BadRequestException("Choose at least one result file.");
        }
        Set<String> formats = new LinkedHashSet<>();
        Map<String, List<ParsedResult>> byCode = new LinkedHashMap<>();
        Map<String, Source> sourceOf = new LinkedHashMap<>();
        List<String> unmatched = new ArrayList<>();
        int tests = 0;
        for (ResultFile f : files) {
            ResultParser.Parsed parsed;
            try {
                parsed = ResultParser.parse(f.filename(), f.content());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException(e.getMessage());
            }
            formats.add(parsed.format().name());
            for (ParsedResult r : parsed.results()) {
                tests++;
                if (r.testCaseCode() == null) {
                    unmatched.add(r.name());
                } else {
                    byCode.computeIfAbsent(r.testCaseCode(), k -> new ArrayList<>()).add(r);
                    sourceOf.putIfAbsent(r.testCaseCode(), Source.valueOf(parsed.format().name()));
                }
            }
        }
        if (tests == 0) {
            throw new BadRequestException("The files hold no test results.");
        }

        Map<String, TestCase> known = cases.list(project).stream().collect(Collectors.toMap(TestCase::code, Function.identity()));
        List<String> rejected = new ArrayList<>();
        List<String> flaky = new ArrayList<>();
        Map<ExecutionStatus, Integer> counts = new EnumMap<>(ExecutionStatus.class);
        for (ExecutionStatus s : ExecutionStatus.values()) {
            counts.put(s, 0);
        }
        Instant now = DbTime.now();
        int[] matched = {0};
        tx.executeWithoutResult(status -> byCode.forEach((code, results) -> {
            TestCase t = known.get(code);
            if (t == null) {
                results.forEach(r -> unmatched.add(r.name() + " (no test case " + code + ")"));
                return;
            }
            if (!t.live()) {
                rejected.add(code);
                return;
            }
            Combined c = combine(results);
            String actual = c.status() == ExecutionStatus.FAILED && c.message().isBlank()
                ? "Failed in an imported run" + (build == null || build.isBlank() ? "." : " of build " + build.trim() + ".") : c.message();
            executions.add(project, new Execution(UUID.randomUUID(), code, c.status(), actual, c.durationMs(), c.attempts(), c.flaky(),
                blankToNull(build), blankToNull(environment), sourceOf.get(code), now));
            // A test the runner skipped did not run in this build; its last real result stays the current one.
            if (c.status() != ExecutionStatus.NOT_RUN) {
                cases.recordResult(project, code, c.status(), actual, now);
            }
            counts.merge(c.status(), 1, Integer::sum);
            if (c.flaky()) {
                flaky.add(code);
            }
            matched[0]++;
        }));
        return new ImportSummary(List.copyOf(formats), tests, matched[0], counts, cap(unmatched), rejected, flaky);
    }

    private record Combined(ExecutionStatus status, String message, Long durationMs, int attempts, boolean flaky) {
    }

    /**
     * One test case can appear more than once in an import (retries written as separate tests, or the same case in two
     * specs). The worst result counts, and a mix of passes and failures marks it flaky.
     */
    static Combined combine(List<ParsedResult> results) {
        ParsedResult worst = results.getFirst();
        for (ParsedResult r : results) {
            if (rank(r.status()) > rank(worst.status())) {
                worst = r;
            }
        }
        boolean passed = results.stream().anyMatch(r -> r.status() == ExecutionStatus.PASSED);
        boolean failed = results.stream().anyMatch(r -> r.status() == ExecutionStatus.FAILED);
        boolean flaky = (passed && failed) || results.stream().anyMatch(ParsedResult::flaky);
        Long duration = results.stream().map(ParsedResult::durationMs).filter(d -> d != null).reduce(Long::sum).orElse(null);
        int attempts = results.stream().mapToInt(ParsedResult::attempts).sum();
        return new Combined(worst.status(), worst.message(), duration, attempts, flaky);
    }

    private static int rank(ExecutionStatus s) {
        return switch (s) {
            case NOT_RUN -> 0;
            case PASSED -> 1;
            case BLOCKED -> 2;
            case FAILED -> 3;
        };
    }

    private static List<String> cap(List<String> names) {
        if (names.size() <= MAX_LISTED) {
            return names;
        }
        List<String> out = new ArrayList<>(names.subList(0, MAX_LISTED));
        out.add("and " + (names.size() - MAX_LISTED) + " more");
        return out;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip().substring(0, Math.min(80, s.strip().length()));
    }
}
