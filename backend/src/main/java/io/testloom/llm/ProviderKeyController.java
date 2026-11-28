package io.testloom.llm;

import io.testloom.auth.CurrentUser;
import io.testloom.common.BadRequestException;
import io.testloom.config.TestLoomProperties;
import io.testloom.core.security.BaseUrlPolicy;
import io.testloom.llm.ProviderKeyStore.KeyView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/provider-keys")
public class ProviderKeyController {

    public record NewKey(@NotBlank @Size(max = 80) String label, @NotNull Provider provider, @Size(max = 500) String baseUrl,
                         @NotBlank @Size(max = 120) String model, @NotBlank @Size(max = 4000) String apiKey) {
    }

    public record TestResult(boolean ok, String message, long latencyMs) {
    }

    private final ProviderKeyStore keys;
    private final LlmClientFactory clients;
    private final CurrentUser user;
    private final TestLoomProperties properties;

    public ProviderKeyController(ProviderKeyStore keys, LlmClientFactory clients, CurrentUser user, TestLoomProperties properties) {
        this.keys = keys;
        this.clients = clients;
        this.user = user;
        this.properties = properties;
    }

    @GetMapping
    public List<KeyView> list() {
        return keys.list(user.id());
    }

    @PostMapping
    public KeyView create(@Valid @RequestBody NewKey body) {
        String apiKey = body.apiKey().trim();
        if (apiKey.length() < 8) {
            throw new BadRequestException("The API key looks too short. Paste the whole key.");
        }
        String baseUrl = body.baseUrl() == null || body.baseUrl().isBlank() ? null : body.baseUrl().trim();
        if (body.provider() == Provider.OPENAI_COMPATIBLE && baseUrl == null) {
            throw new BadRequestException("An OpenAI-compatible key needs the server's base URL.");
        }
        if (baseUrl != null) {
            try {
                BaseUrlPolicy.check(baseUrl, properties.allowPrivateBaseUrls());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException(e.getMessage());
            }
        }
        return keys.create(user.id(), body.label().trim(), body.provider(), baseUrl, body.model().trim(), apiKey);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        keys.delete(id, user.id());
    }

    @PostMapping("/{id}/test")
    public TestResult test(@PathVariable UUID id) {
        LlmClient client = clients.forKey(id, user.id());
        long start = System.nanoTime();
        try {
            client.complete(new LlmRequest("Reply with the single word OK.", "Connection test", 16));
            return new TestResult(true, "Connected.", (System.nanoTime() - start) / 1_000_000);
        } catch (LlmException e) {
            return new TestResult(false, e.getMessage(), (System.nanoTime() - start) / 1_000_000);
        }
    }
}
