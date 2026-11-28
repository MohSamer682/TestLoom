package io.testloom.support;

import io.testloom.llm.LlmClient;
import io.testloom.llm.LlmRequest;
import io.testloom.llm.LlmResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/** Replays recorded model replies in order and keeps every request it was sent. */
public class FakeLlm implements LlmClient {

    public final ConcurrentLinkedDeque<String> replies = new ConcurrentLinkedDeque<>();
    public final List<LlmRequest> requests = new java.util.concurrent.CopyOnWriteArrayList<>();

    public FakeLlm reply(String... texts) {
        replies.addAll(List.of(texts));
        return this;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        requests.add(request);
        String next = replies.poll();
        if (next == null) {
            throw new AssertionError("The fake model ran out of replies; request was:\n" + request.user());
        }
        return new LlmResponse(next, 100, 50);
    }

    public List<String> prompts() {
        return new ArrayList<>(requests.stream().map(LlmRequest::user).toList());
    }
}
