package io.testloom.requirement;

import io.testloom.auth.CurrentUser;
import io.testloom.common.BadRequestException;
import io.testloom.core.model.Priority;
import io.testloom.core.model.QualityCharacteristic;
import io.testloom.core.model.RequirementType;
import io.testloom.core.model.ReviewStatus;
import io.testloom.core.risk.RiskLevel;
import io.testloom.project.ProjectStore;
import io.testloom.requirement.RequirementStore.Finding;
import io.testloom.requirement.RequirementStore.Requirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RequirementController {

    /** Every field is optional; only what is sent changes. */
    public record Patch(@Size(max = 200) String title, @Size(max = 20000) String statement, RequirementType type,
                        QualityCharacteristic qualityCharacteristic, @Size(max = 120) String feature, Priority likelihood, Priority impact,
                        @Size(max = 4000) String priorityRationale, List<@Size(max = 2000) String> acceptanceCriteria, ReviewStatus status) {
    }

    private final RequirementStore requirements;
    private final ProjectStore projects;
    private final CurrentUser user;

    public RequirementController(RequirementStore requirements, ProjectStore projects, CurrentUser user) {
        this.requirements = requirements;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/projects/{id}/requirements")
    public List<Requirement> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return requirements.list(id);
    }

    @PostMapping("/projects/{id}/requirements/approve-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approveAll(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        requirements.approveAll(id);
    }

    @GetMapping("/projects/{id}/findings")
    public List<Finding> findings(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return requirements.findings(id);
    }

    public record FindingPatch(boolean resolved) {
    }

    @PatchMapping("/findings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resolve(@PathVariable UUID id, @RequestBody FindingPatch body) {
        requirements.resolveFinding(id, user.id(), body.resolved());
    }

    @PatchMapping("/requirements/{id}")
    public Requirement patch(@PathVariable UUID id, @Valid @RequestBody Patch p) {
        Requirement r = requirements.owned(id, user.id());
        RequirementType type = p.type() != null ? p.type() : r.type();
        QualityCharacteristic qc = p.type() == null && p.qualityCharacteristic() == null ? r.qualityCharacteristic() : p.qualityCharacteristic();
        if (type == RequirementType.NON_FUNCTIONAL && qc == null) {
            throw new BadRequestException("A non-functional requirement needs its ISO 25010 quality characteristic.");
        }
        Priority likelihood = p.likelihood() != null ? p.likelihood() : r.likelihood();
        Priority impact = p.impact() != null ? p.impact() : r.impact();
        Requirement updated = new Requirement(r.id(), r.code(), text(p.title(), r.title()), text(p.statement(), r.statement()), type, qc,
            text(p.feature(), r.feature()), likelihood, impact, RiskLevel.of(likelihood, impact), text(p.priorityRationale(), r.priorityRationale()),
            r.sourceRef(), p.acceptanceCriteria() != null ? p.acceptanceCriteria() : r.acceptanceCriteria(), p.status() != null ? p.status() : r.status());
        requirements.update(updated);
        return updated;
    }

    private static String text(String value, String current) {
        if (value == null) {
            return current;
        }
        if (value.isBlank()) {
            throw new BadRequestException("A requirement field cannot be emptied.");
        }
        return value.trim();
    }
}
