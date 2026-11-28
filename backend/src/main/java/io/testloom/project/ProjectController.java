package io.testloom.project;

import io.testloom.auth.CurrentUser;
import io.testloom.project.ProjectStore.ProjectView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    public record NewProject(@NotBlank @Size(max = 120) String name, @Size(max = 300) String description, @Size(max = 20000) String sutNotes) {
    }

    private final ProjectStore projects;
    private final CurrentUser user;

    public ProjectController(ProjectStore projects, CurrentUser user) {
        this.projects = projects;
        this.user = user;
    }

    @GetMapping
    public List<ProjectView> list() {
        return projects.list(user.id());
    }

    @PostMapping
    public ProjectView create(@Valid @RequestBody NewProject body) {
        return projects.create(user.id(), body.name().trim(), body.description() == null ? "" : body.description().trim(),
            body.sutNotes() == null ? "" : body.sutNotes().trim());
    }

    @GetMapping("/{id}")
    public ProjectView get(@PathVariable UUID id) {
        return projects.get(id, user.id());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        projects.delete(id, user.id());
    }
}
