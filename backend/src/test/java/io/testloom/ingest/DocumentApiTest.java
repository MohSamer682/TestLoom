package io.testloom.ingest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.ApiTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class DocumentApiTest extends ApiTest {

    @Test
    void uploadsPastesListsAndDeletes() throws Exception {
        var ana = signUp();
        String project = postJson(ana, "/api/projects", Map.of("name", "Leave")).get("id").asText();
        mvc.perform(multipart("/api/projects/" + project + "/documents")
                .file(new MockMultipartFile("file", "srs.txt", "text/plain", "Employees submit leave.".getBytes()))
                .param("kind", "SRS").session(ana).header("X-TestLoom-Client", "web"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.filename").value("srs.txt")).andExpect(jsonPath("$.charCount").value(23));
        var pasted = postJson(ana, "/api/projects/" + project + "/documents/text", Map.of("title", "Stories", "kind", "USER_STORIES", "text", "As a manager I approve leave."));

        mvc.perform(get("/api/projects/" + project + "/documents").session(ana)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(write(delete("/api/documents/" + pasted.get("id").asText()), signUp())).andExpect(status().isNotFound());
        mvc.perform(write(delete("/api/documents/" + pasted.get("id").asText()), ana)).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/" + project + "/documents").session(ana)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void refusesEmptyPastes() throws Exception {
        var ana = signUp();
        String project = postJson(ana, "/api/projects", Map.of("name", "Leave")).get("id").asText();
        mvc.perform(write(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/projects/" + project + "/documents/text"), ana)
                .content("{\"title\":\"x\",\"kind\":\"SRS\",\"text\":\"  \"}"))
            .andExpect(status().isBadRequest());
    }
}
