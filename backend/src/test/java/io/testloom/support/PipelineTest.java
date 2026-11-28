package io.testloom.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.testloom.llm.LlmClientFactory;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** API tests that drive whole runs against a fake model. */
public abstract class PipelineTest extends ApiTest {

    @MockitoBean
    protected LlmClientFactory clients;

    protected FakeLlm llm;
    protected MockHttpSession session;
    protected String project;

    @BeforeEach
    void setUpProject() throws Exception {
        llm = new FakeLlm();
        when(clients.forKey(any(), any())).thenReturn(llm);
        session = signUp();
        project = postJson(session, "/api/projects", Map.of("name", "Leave", "description", "Leave requests for employees")).get("id").asText();
    }

    protected void addDocument(String text) throws Exception {
        postJson(session, "/api/projects/" + project + "/documents/text", Map.of("title", "srs.md", "kind", "SRS", "text", text));
    }

    protected JsonNode run(String kind, Map<String, Object> extra) throws Exception {
        var body = new java.util.HashMap<String, Object>(Map.of("kind", kind, "providerKeyId", UUID.randomUUID().toString()));
        body.putAll(extra);
        JsonNode run = postJson(session, "/api/projects/" + project + "/runs", body);
        for (int i = 0; i < 200; i++) {
            run = getJson(session, "/api/runs/" + run.get("id").asText());
            if (!"RUNNING".equals(run.get("status").asText())) {
                return run;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Run did not finish: " + run);
    }

    protected JsonNode get(String path) throws Exception {
        return getJson(session, "/api/projects/" + project + path);
    }
}
