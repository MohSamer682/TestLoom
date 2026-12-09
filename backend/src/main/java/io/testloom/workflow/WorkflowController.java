package io.testloom.workflow;

import io.testloom.auth.CurrentUser;
import io.testloom.project.ProjectStore;
import io.testloom.workflow.WorkflowStore.Comment;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Drafts, comments and approvals of the business analysis and the test plan built on it. Runs start at /runs. */
@RestController
@RequestMapping("/api/projects/{id}/workflow")
public class WorkflowController {

    public record NewComment(String targetId, String body) {
    }

    private final WorkflowService workflow;
    private final ProjectStore projects;
    private final CurrentUser user;

    public WorkflowController(WorkflowService workflow, ProjectStore projects, CurrentUser user) {
        this.workflow = workflow;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping
    public WorkflowService.WorkflowView view(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return workflow.view(id);
    }

    @PostMapping("/{stage}/comments")
    public Comment comment(@PathVariable UUID id, @PathVariable WorkflowStage stage, @RequestBody NewComment body) {
        projects.requireOwned(id, user.id());
        return workflow.comment(id, stage, body.targetId(), body.body());
    }

    @DeleteMapping("/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable UUID id, @PathVariable UUID commentId) {
        projects.requireOwned(id, user.id());
        workflow.deleteComment(id, commentId);
    }

    @PostMapping("/{stage}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable UUID id, @PathVariable WorkflowStage stage) {
        projects.requireOwned(id, user.id());
        workflow.approve(id, stage);
    }
}
