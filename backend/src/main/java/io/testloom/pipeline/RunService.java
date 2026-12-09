package io.testloom.pipeline;

import io.testloom.common.BadRequestException;
import io.testloom.common.ConflictException;
import io.testloom.common.NotFoundException;
import io.testloom.core.model.Framework;
import io.testloom.llm.LlmClient;
import io.testloom.llm.LlmClientFactory;
import io.testloom.llm.LlmException;
import io.testloom.llm.LlmResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class RunService {

    public record RunRequest(RunKind kind, UUID providerKeyId, Framework framework, boolean replace) {
    }

    private static final Logger log = LoggerFactory.getLogger(RunService.class);

    private final RunStore runs;
    private final RunEvents events;
    private final LlmClientFactory clients;
    private final ExecutorService executor;
    private final Map<StageName, Stage> stages;

    public RunService(RunStore runs, RunEvents events, LlmClientFactory clients, ExecutorService runExecutor, List<Stage> stages) {
        this.runs = runs;
        this.events = events;
        this.clients = clients;
        this.executor = runExecutor;
        this.stages = stages.stream().collect(Collectors.toMap(Stage::name, Function.identity()));
    }

    @EventListener(ApplicationReadyEvent.class)
    void cleanUp() {
        int n = runs.failOrphans();
        if (n > 0) {
            log.warn("Marked {} unfinished runs as failed after a restart", n);
        }
    }

    static List<StageName> plan(RunKind kind) {
        return switch (kind) {
            case ANALYSE -> List.of(StageName.ANALYSE);
            case GENERATE_TESTS -> List.of(StageName.DESIGN, StageName.WRITE, StageName.GAP_FILL);
            case AUTOMATE -> List.of(StageName.AUTOMATE);
            case BUSINESS_ANALYSIS -> List.of(StageName.BUSINESS_ANALYSIS);
            case REVISE_ANALYSIS -> List.of(StageName.REVISE_ANALYSIS);
            case PLAN_TESTS -> List.of(StageName.PLAN_TESTS);
            case REVISE_TEST_PLAN -> List.of(StageName.REVISE_TEST_PLAN);
        };
    }

    public synchronized RunStore.RunView start(UUID project, UUID owner, RunRequest request) {
        if (request.kind() == null) {
            throw new BadRequestException("Choose what to run.");
        }
        if (request.kind() == RunKind.AUTOMATE && request.framework() == null) {
            throw new BadRequestException("Choose Selenium + Java or Cypress for the automation project.");
        }
        if (runs.running(project)) {
            throw new ConflictException("A run is already in progress for this project.");
        }
        List<StageName> plan = plan(request.kind());
        stages.get(plan.get(0)).check(project);
        LlmClient llm = client(request.providerKeyId(), owner);
        UUID id = runs.create(project, request.providerKeyId(), request.kind(), request.framework(), request.replace(), plan);
        executor.submit(() -> execute(id, project, llm, request, plan));
        return runs.get(id);
    }

    private LlmClient client(UUID providerKeyId, UUID owner) {
        try {
            if (providerKeyId != null) {
                return clients.forKey(providerKeyId, owner);
            }
        } catch (NotFoundException e) {
            // another user's key reads as no key
        }
        throw new BadRequestException("Choose one of your AI keys.");
    }

    private void execute(UUID id, UUID project, LlmClient llm, RunRequest request, List<StageName> plan) {
        for (int i = 0; i < plan.size(); i++) {
            int position = i;
            AtomicInteger in = new AtomicInteger();
            AtomicInteger out = new AtomicInteger();
            LlmClient counting = r -> {
                LlmResponse response = llm.complete(r);
                in.addAndGet(response.inputTokens());
                out.addAndGet(response.outputTokens());
                return response;
            };
            update(id, position, RunStatus.RUNNING, "Waiting for the model", in, out);
            try {
                String detail = stages.get(plan.get(i)).run(new Stage.Context(project, counting, request.framework(), request.replace(),
                    message -> update(id, position, RunStatus.RUNNING, message, in, out)));
                update(id, position, RunStatus.SUCCEEDED, detail, in, out);
            } catch (StageException | LlmException e) {
                fail(id, position, e.getMessage(), in, out);
                return;
            } catch (RuntimeException e) {
                log.error("Run {} stage {} failed", id, plan.get(i), e);
                fail(id, position, "The stage failed on the server. Check the server log.", in, out);
                return;
            }
        }
        runs.finish(id, RunStatus.SUCCEEDED, null);
        events.publish(runs.get(id));
    }

    private void fail(UUID id, int position, String message, AtomicInteger in, AtomicInteger out) {
        runs.stage(id, position, RunStatus.FAILED, message, in.get(), out.get());
        runs.finish(id, RunStatus.FAILED, message);
        events.publish(runs.get(id));
    }

    private void update(UUID id, int position, RunStatus status, String detail, AtomicInteger in, AtomicInteger out) {
        runs.stage(id, position, status, detail, in.get(), out.get());
        events.publish(runs.get(id));
    }
}
