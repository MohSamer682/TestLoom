package io.testloom.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Boots the whole app against in-memory H2 (PostgreSQL mode) and signs users in through the real API. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class ApiTest {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper json;

    protected MockHttpSession signUp() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String email = "u" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        mvc.perform(post("/api/auth/register").session(session).header("X-TestLoom-Client", "web")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\",\"email\":\"" + email + "\",\"password\":\"correct-horse-battery\"}"))
            .andExpect(status().isOk());
        return session;
    }

    protected MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder builder, MockHttpSession session) {
        return builder.session(session).header("X-TestLoom-Client", "web").contentType(MediaType.APPLICATION_JSON);
    }

    protected JsonNode postJson(MockHttpSession session, String path, Object body) throws Exception {
        String out = mvc.perform(write(post(path), session).content(json.writeValueAsString(body)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(out);
    }

    protected JsonNode getJson(MockHttpSession session, String path) throws Exception {
        String out = mvc.perform(get(path).session(session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return out.isEmpty() ? null : json.readTree(out);
    }
}
