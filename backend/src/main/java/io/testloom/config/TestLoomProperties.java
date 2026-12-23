package io.testloom.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "testloom")
public record TestLoomProperties(String masterKey, boolean allowPrivateBaseUrls, Llm llm) {

    public TestLoomProperties {
        llm = llm == null ? new Llm(null, 0, 0) : llm;
    }

    /** Model call settings; a missing or non-positive value falls back to the default. */
    public record Llm(Duration timeout, int maxOutputTokens, int chunkChars) {

        public Llm {
            timeout = timeout == null ? Duration.ofSeconds(300) : timeout;
            maxOutputTokens = maxOutputTokens <= 0 ? 16000 : maxOutputTokens;
            chunkChars = chunkChars <= 0 ? 24000 : chunkChars;
        }
    }
}
