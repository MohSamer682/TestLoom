package io.testloom.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "testloom")
public record TestLoomProperties(String masterKey, boolean allowPrivateBaseUrls, Llm llm) {

    public record Llm(Duration timeout, int maxOutputTokens, int chunkChars) {
    }
}
