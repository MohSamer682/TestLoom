package io.testloom.llm;

public interface LlmClient {
    LlmResponse complete(LlmRequest request);
}
