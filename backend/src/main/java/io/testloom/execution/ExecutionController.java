package io.testloom.execution;

import io.testloom.auth.CurrentUser;
import io.testloom.execution.ExecutionService.ImportSummary;
import io.testloom.execution.ExecutionService.ResultFile;
import io.testloom.execution.ExecutionStore.Execution;
import io.testloom.project.ProjectStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/projects/{id}")
public class ExecutionController {

    private final ExecutionService service;
    private final ExecutionStore executions;
    private final ProjectStore projects;
    private final CurrentUser user;

    public ExecutionController(ExecutionService service, ExecutionStore executions, ProjectStore projects, CurrentUser user) {
        this.service = service;
        this.executions = executions;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/executions")
    public List<Execution> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return executions.list(id);
    }

    /** Result files from a CI run of the generated suites: JUnit XML, testng-results.xml, Mochawesome JSON or Allure results. */
    @PostMapping("/results/import")
    public ImportSummary importResults(@PathVariable UUID id, @RequestParam("files") List<MultipartFile> files,
                                       @RequestParam(value = "build", required = false) String build,
                                       @RequestParam(value = "environment", required = false) String environment) throws IOException {
        projects.requireOwned(id, user.id());
        List<ResultFile> read = new ArrayList<>();
        for (MultipartFile f : files) {
            if (!f.isEmpty()) {
                read.add(new ResultFile(f.getOriginalFilename() == null ? "results" : f.getOriginalFilename(), f.getBytes()));
            }
        }
        return service.importFiles(id, read, build, environment);
    }
}
