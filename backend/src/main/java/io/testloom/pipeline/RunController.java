package io.testloom.pipeline;

import io.testloom.auth.CurrentUser;
import io.testloom.project.ProjectStore;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
public class RunController {

    private final RunService service;
    private final RunStore runs;
    private final RunEvents events;
    private final ProjectStore projects;
    private final CurrentUser user;

    public RunController(RunService service, RunStore runs, RunEvents events, ProjectStore projects, CurrentUser user) {
        this.service = service;
        this.runs = runs;
        this.events = events;
        this.projects = projects;
        this.user = user;
    }

    @PostMapping("/projects/{id}/runs")
    public RunStore.RunView start(@PathVariable UUID id, @RequestBody RunService.RunRequest body) {
        projects.requireOwned(id, user.id());
        return service.start(id, user.id(), body);
    }

    @GetMapping("/projects/{id}/runs/latest")
    public ResponseEntity<RunStore.RunView> latest(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return runs.latest(id).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/runs/{id}")
    public RunStore.RunView get(@PathVariable UUID id) {
        return runs.owned(id, user.id());
    }

    @GetMapping(path = "/runs/{id}/events", produces = "text/event-stream")
    public SseEmitter events(@PathVariable UUID id) {
        return events.subscribe(id, runs.owned(id, user.id()));
    }
}
