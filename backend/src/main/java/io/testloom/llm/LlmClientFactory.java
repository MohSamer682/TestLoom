package io.testloom.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.testloom.config.TestLoomProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class LlmClientFactory {

    private final ProviderKeyStore keys;
    private final HttpClient http;
    private final ObjectMapper json;
    private final TestLoomProperties properties;

    public LlmClientFactory(ProviderKeyStore keys, HttpClient llmHttpClient, ObjectMapper json, TestLoomProperties properties) {
        this.keys = keys;
        this.http = llmHttpClient;
        this.json = json;
        this.properties = properties;
    }

    public LlmClient forKey(UUID providerKeyId, UUID ownerId) {
        ProviderKeyStore.KeySecret k = keys.secret(providerKeyId, ownerId);
        Duration timeout = properties.llm() == null || properties.llm().timeout() == null ? Duration.ofSeconds(120) : properties.llm().timeout();
        return LlmClients.create(k.provider(), k.baseUrl(), k.model(), k.apiKey(), http, json, timeout, Duration.ofSeconds(2));
    }
}
