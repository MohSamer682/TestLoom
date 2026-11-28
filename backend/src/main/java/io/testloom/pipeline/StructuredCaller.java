package io.testloom.pipeline;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.testloom.core.json.JsonExtractor;
import io.testloom.llm.LlmClient;
import io.testloom.llm.LlmRequest;
import java.util.List;
import java.util.function.Function;

/**
 * Asks the model for JSON, binds it and validates it in code. On any error it retries once with the errors
 * listed, then gives up with a readable message. Callers save nothing until this returns.
 */
public final class StructuredCaller {

    static final ObjectMapper JSON = JsonMapper.builder()
        .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
        .build();

    private StructuredCaller() {
    }

    public static <T> T call(LlmClient client, String system, String user, int maxTokens, Class<T> type, Function<T, List<String>> validator) {
        String prompt = user;
        List<String> errors = List.of();
        for (int attempt = 0; attempt < 2; attempt++) {
            String reply = client.complete(new LlmRequest(system, prompt, maxTokens)).text();
            try {
                T value = JSON.readValue(JsonExtractor.extract(reply), type);
                errors = validator.apply(value);
                if (errors.isEmpty()) {
                    return value;
                }
            } catch (Exception e) {
                errors = List.of("The reply was not valid JSON for the schema: " + firstLine(e.getMessage()));
            }
            prompt = user + "\n\nYour previous reply was rejected for these reasons:\n- " + String.join("\n- ", errors)
                + "\nReply again with the complete corrected JSON only.";
        }
        throw new StageException("The model's reply failed validation twice: " + String.join("; ", errors.subList(0, Math.min(5, errors.size())))
            + (errors.size() > 5 ? " (and " + (errors.size() - 5) + " more)" : ""));
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "unreadable reply";
        }
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }
}
