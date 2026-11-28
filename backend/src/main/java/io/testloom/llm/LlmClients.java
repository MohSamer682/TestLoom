package io.testloom.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;

/** HTTP adapters for each provider, with retry on 429, 5xx and network errors. */
public final class LlmClients {

    static final int MAX_RETRIES = 3;

    private LlmClients() {
    }

    public static LlmClient create(Provider provider, String baseUrl, String model, String apiKey, HttpClient http,
                                   ObjectMapper json, Duration timeout, Duration backoff) {
        String base = trim(baseUrl != null && !baseUrl.isBlank() ? baseUrl : provider.defaultBaseUrl());
        Caller caller = new Caller(http, json, timeout, backoff, apiKey);
        return switch (provider) {
            case ANTHROPIC -> request -> {
                ObjectNode body = json.createObjectNode().put("model", model).put("max_tokens", request.maxOutputTokens()).put("system", request.system());
                body.putArray("messages").addObject().put("role", "user").put("content", request.user());
                JsonNode r = caller.post(base + "/v1/messages", Map.of("x-api-key", apiKey, "anthropic-version", "2023-06-01"), body);
                StringBuilder text = new StringBuilder();
                r.path("content").forEach(c -> {
                    if ("text".equals(c.path("type").asText())) {
                        text.append(c.path("text").asText());
                    }
                });
                return new LlmResponse(text.toString(), r.path("usage").path("input_tokens").asInt(), r.path("usage").path("output_tokens").asInt());
            };
            case OPENAI, OPENAI_COMPATIBLE -> request -> {
                ObjectNode body = json.createObjectNode().put("model", model);
                // OpenAI's own newer models take max_completion_tokens; most compatible servers still read max_tokens.
                body.put(provider == Provider.OPENAI ? "max_completion_tokens" : "max_tokens", request.maxOutputTokens());
                var messages = body.putArray("messages");
                messages.addObject().put("role", "system").put("content", request.system());
                messages.addObject().put("role", "user").put("content", request.user());
                JsonNode r = caller.post(base + "/chat/completions", Map.of("Authorization", "Bearer " + apiKey), body);
                return new LlmResponse(r.path("choices").path(0).path("message").path("content").asText(""),
                    r.path("usage").path("prompt_tokens").asInt(), r.path("usage").path("completion_tokens").asInt());
            };
            case GEMINI -> request -> {
                ObjectNode body = json.createObjectNode();
                body.putObject("systemInstruction").putArray("parts").addObject().put("text", request.system());
                body.putArray("contents").addObject().put("role", "user").putArray("parts").addObject().put("text", request.user());
                body.putObject("generationConfig").put("maxOutputTokens", request.maxOutputTokens());
                JsonNode r = caller.post(base + "/v1beta/models/" + model + ":generateContent", Map.of("x-goog-api-key", apiKey), body);
                StringBuilder text = new StringBuilder();
                r.path("candidates").path(0).path("content").path("parts").forEach(p -> text.append(p.path("text").asText()));
                return new LlmResponse(text.toString(), r.path("usageMetadata").path("promptTokenCount").asInt(),
                    r.path("usageMetadata").path("candidatesTokenCount").asInt());
            };
        };
    }

    private static String trim(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private record Caller(HttpClient http, ObjectMapper json, Duration timeout, Duration backoff, String apiKey) {

        JsonNode post(String url, Map<String, String> headers, JsonNode body) {
            LlmException last = null;
            for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
                if (attempt > 0) {
                    sleep(backoff.multipliedBy(1L << (attempt - 1)));
                }
                try {
                    return once(url, headers, body);
                } catch (LlmException e) {
                    if (!e.retryable()) {
                        throw e;
                    }
                    last = e;
                }
            }
            throw last;
        }

        private JsonNode once(String url, Map<String, String> headers, JsonNode body) {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
            headers.forEach(b::header);
            HttpResponse<String> response;
            try {
                response = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            } catch (HttpTimeoutException e) {
                throw new LlmException("The provider did not answer within " + timeout.toSeconds() + " seconds.", true);
            } catch (IOException e) {
                throw new LlmException("Could not reach the provider: " + safe(String.valueOf(e.getMessage())), true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmException("The call to the provider was interrupted.", false);
            }
            int s = response.statusCode();
            if (s >= 200 && s < 300) {
                try {
                    return json.readTree(response.body());
                } catch (IOException e) {
                    throw new LlmException("The provider sent a reply that is not JSON.", false);
                }
            }
            String detail = safe(errorText(response.body()));
            if (s == 429) {
                throw new LlmException("The provider is rate limiting this key (HTTP 429): " + detail, true);
            }
            if (s >= 500) {
                throw new LlmException("The provider had a server error (HTTP " + s + "): " + detail, true);
            }
            if (s == 401 || s == 403) {
                throw new LlmException("The provider refused the key (HTTP " + s + "): " + detail, false);
            }
            throw new LlmException("The provider rejected the request (HTTP " + s + "): " + detail, false);
        }

        private String errorText(String body) {
            try {
                JsonNode n = json.readTree(body);
                JsonNode m = n.path("error").path("message");
                if (m.isTextual()) {
                    return m.asText();
                }
                if (n.path("error").isTextual()) {
                    return n.path("error").asText();
                }
            } catch (IOException ignored) {
                // fall through to the raw body
            }
            return body.length() > 300 ? body.substring(0, 300) : body;
        }

        /** Providers sometimes echo the key back in errors; never pass it on. */
        private String safe(String text) {
            return apiKey.isEmpty() ? text : text.replace(apiKey, "****");
        }

        private static void sleep(Duration d) {
            try {
                Thread.sleep(d);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
