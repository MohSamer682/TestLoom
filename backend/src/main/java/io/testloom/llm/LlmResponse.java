package io.testloom.llm;

public record LlmResponse(String text, int inputTokens, int outputTokens) {
}
