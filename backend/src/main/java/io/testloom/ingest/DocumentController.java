package io.testloom.ingest;

import io.testloom.auth.CurrentUser;
import io.testloom.common.BadRequestException;
import io.testloom.core.model.DocumentKind;
import io.testloom.ingest.DocumentStore.DocumentInfo;
import io.testloom.project.ProjectStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class DocumentController {

    public record PastedText(@NotBlank @Size(max = 255) String title, @NotNull DocumentKind kind, @NotBlank @Size(max = 2_000_000) String text) {
    }

    private final DocumentStore documents;
    private final ProjectStore projects;
    private final CurrentUser user;

    public DocumentController(DocumentStore documents, ProjectStore projects, CurrentUser user) {
        this.documents = documents;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/projects/{id}/documents")
    public List<DocumentInfo> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return documents.list(id);
    }

    @PostMapping("/projects/{id}/documents")
    public DocumentInfo upload(@PathVariable UUID id, @RequestParam("file") MultipartFile file,
                               @RequestParam(value = "kind", defaultValue = "SRS") DocumentKind kind) throws IOException {
        projects.requireOwned(id, user.id());
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "document" : file.getOriginalFilename();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        if (file.isEmpty()) {
            throw new BadRequestException(name + " is empty.");
        }
        return documents.add(id, name, kind, TextExtractor.extract(name, file.getBytes()));
    }

    @PostMapping("/projects/{id}/documents/text")
    public DocumentInfo paste(@PathVariable UUID id, @Valid @RequestBody PastedText body) {
        projects.requireOwned(id, user.id());
        return documents.add(id, body.title().trim(), body.kind(), body.text().strip());
    }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        documents.delete(id, user.id());
    }
}
