package io.testloom.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LlmClientsTest {

    record Reply(int status, String body) {
    }

    record Seen(String path, Map<String, List<String>> headers, String body) {
    }

    HttpServer server;
    final Deque<Reply> replies = new ArrayDeque<>();
    final List<Seen> seen = new ArrayList<>();
    final ObjectMapper json = new ObjectMapper();
    final HttpClient http = HttpClient.newHttpClient();
    String base;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            seen.add(new Seen(ex.getRequestURI().getPath(), ex.getRequestHeaders(), new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Reply r = replies.isEmpty() ? new Reply(500, "{}") : replies.poll();
            byte[] out = r.body().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(r.status(), out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private LlmClient client(Provider provider, String url) {
        return LlmClients.create(provider, url, "claude-opus-5-5", "sk-secret-9999", http, json, Duration.ofSeconds(5), Duration.ofMillis(1));
    }

    private static final LlmRequest REQUEST = new LlmRequest("You are a test designer.", "List requirements.", 100);

    @Test
    void anthropicSendsKeyHeaderAndParsesTextAndTokens() {
        replies.add(new Reply(200, "{\"content\":[{\"type\":\"text\",\"text\":\"hello\"}],\"usage\":{\"input_tokens\":12,\"output_tokens\":3}}"));
        LlmResponse r = client(Provider.ANTHROPIC, base).complete(REQUEST);
        assertEquals(new LlmResponse("hello", 12, 3), r);
        assertEquals("/v1/messages", seen.get(0).path());
        assertEquals("sk-secret-9999", seen.get(0).headers().get("X-api-key").get(0));
        assertTrue(seen.get(0).body().contains("\"system\":\"You are a test designer.\""));
    }

    @Test
    void openAiSendsBearerAndParsesChoices() {
        replies.add(new Reply(200, "{\"choices\":[{\"message\":{\"content\":\"hi\"}}],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":2}}"));
        LlmResponse r = client(Provider.OPENAI_COMPATIBLE, base + "/v1").complete(REQUEST);
        assertEquals(new LlmResponse("hi", 7, 2), r);
        assertEquals("/v1/chat/completions", seen.get(0).path());
        assertEquals("Bearer sk-secret-9999", seen.get(0).headers().get("Authorization").get(0));
    }

    @Test
    void geminiSendsGoogleKeyAndParsesCandidates() {
        replies.add(new Reply(200, "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"a\"},{\"text\":\"b\"}]}}],\"usageMetadata\":{\"promptTokenCount\":5,\"candidatesTokenCount\":4}}"));
        LlmResponse r = client(Provider.GEMINI, base).complete(REQUEST);
        assertEquals(new LlmResponse("ab", 5, 4), r);
        assertEquals("/v1beta/models/claude-opus-5-5:generateContent", seen.get(0).path());
        assertEquals("sk-secret-9999", seen.get(0).headers().get("X-goog-api-key").get(0));
    }

    @Test
    void retriesRateLimitsThenSucceeds() {
        replies.add(new Reply(429, "{\"error\":{\"message\":\"slow down\"}}"));
        replies.add(new Reply(503, "{}"));
        replies.add(new Reply(200, "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}"));
        assertEquals("ok", client(Provider.ANTHROPIC, base).complete(REQUEST).text());
        assertEquals(3, seen.size());
    }

    @Test
    void givesUpAfterThreeRetries() {
        for (int i = 0; i < 4; i++) {
            replies.add(new Reply(429, "{\"error\":{\"message\":\"slow down\"}}"));
        }
        var e = assertThrows(LlmException.class, () -> client(Provider.ANTHROPIC, base).complete(REQUEST));
        assertEquals(4, seen.size());
        assertEquals("The provider is rate limiting this key (HTTP 429): slow down", e.getMessage());
    }

    @Test
    void badKeyFailsAtOnceWithoutEchoingTheKey() {
        replies.add(new Reply(401, "{\"error\":{\"message\":\"invalid x-api-key sk-secret-9999\"}}"));
        var e = assertThrows(LlmException.class, () -> client(Provider.ANTHROPIC, base).complete(REQUEST));
        assertEquals(1, seen.size());
        assertFalse(e.getMessage().contains("sk-secret-9999"), e.getMessage());
        assertTrue(e.getMessage().startsWith("The provider refused the key (HTTP 401)"), e.getMessage());
    }
}
