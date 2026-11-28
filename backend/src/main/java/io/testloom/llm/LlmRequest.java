package io.testloom.llm;

public record LlmRequest(String system, String user, int maxOutputTokens) {
}
