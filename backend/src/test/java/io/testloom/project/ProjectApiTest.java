package io.testloom.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.ApiTest;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProjectApiTest extends ApiTest {

    @Test
    void createsListsAndDeletesOwnProjects() throws Exception {
        var ana = signUp();
        var created = postJson(ana, "/api/projects", Map.of("name", "Leave", "description", "Leave requests", "sutNotes", "Staging"));
        assertEquals("Leave", created.get("name").asText());
        assertEquals(0, created.get("counts").get("requirements").asInt());

        mvc.perform(get("/api/projects").session(ana)).andExpect(jsonPath("$[0].name").value("Leave"));
        mvc.perform(write(delete("/api/projects/" + created.get("id").asText()), ana)).andExpect(status().isNoContent());
        mvc.perform(get("/api/projects").session(ana)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anotherUsersProjectIsNotFound() throws Exception {
        var ana = signUp();
        var bo = signUp();
        String id = postJson(ana, "/api/projects", Map.of("name", "Leave")).get("id").asText();
        mvc.perform(get("/api/projects/" + id).session(bo)).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("This project does not exist or is not yours."));
        mvc.perform(write(delete("/api/projects/" + id), bo)).andExpect(status().isNotFound());
    }

    @Test
    void needsAName() throws Exception {
        mvc.perform(write(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/projects"), signUp()).content("{\"name\":\" \"}"))
            .andExpect(status().isBadRequest());
    }
}
