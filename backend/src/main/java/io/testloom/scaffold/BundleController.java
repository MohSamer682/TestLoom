package io.testloom.scaffold;

import io.testloom.auth.CurrentUser;
import io.testloom.core.model.Framework;
import io.testloom.project.ProjectStore;
import io.testloom.scaffold.BundleStore.Bundle;
import io.testloom.scaffold.BundleStore.Summary;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class BundleController {

    private final BundleStore bundles;
    private final ProjectStore projects;
    private final CurrentUser user;

    public BundleController(BundleStore bundles, ProjectStore projects, CurrentUser user) {
        this.bundles = bundles;
        this.projects = projects;
        this.user = user;
    }

    @GetMapping("/projects/{id}/bundles")
    public List<Summary> list(@PathVariable UUID id) {
        projects.requireOwned(id, user.id());
        return bundles.list(id);
    }

    @GetMapping("/bundles/{id}")
    public Bundle get(@PathVariable UUID id) {
        return bundles.owned(id, user.id());
    }

    @GetMapping("/bundles/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) throws IOException {
        Bundle b = bundles.owned(id, user.id());
        var out = new ByteArrayOutputStream();
        String root = b.framework() == Framework.SELENIUM_JAVA ? "selenium-tests/" : "cypress-tests/";
        try (var zip = new ZipOutputStream(out)) {
            for (var f : b.files()) {
                zip.putNextEntry(new ZipEntry(root + f.path()));
                zip.write(f.content().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + root.replace("/", "") + ".zip\"").body(out.toByteArray());
    }
}
