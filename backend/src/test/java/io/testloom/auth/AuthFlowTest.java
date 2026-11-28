package io.testloom.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.ApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class AuthFlowTest extends ApiTest {

    private static final String BODY = "{\"displayName\":\"Ana\",\"email\":\"ana@example.com\",\"password\":\"correct-horse-battery\"}";

    @Test
    void registersSignsInAndRefusesDuplicatesAndBadPasswords() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/register").session(session).header("X-TestLoom-Client", "web").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("ana@example.com"));

        mvc.perform(post("/api/auth/register").header("X-TestLoom-Client", "web").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isConflict());
        mvc.perform(post("/api/auth/login").header("X-TestLoom-Client", "web").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ana@example.com\",\"password\":\"wrong-password-1\"}"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Email or password is incorrect."));
    }

    @Test
    void refusesWritesWithoutTheClientHeaderAndReadsWithoutASession() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/projects")).andExpect(status().isUnauthorized());
    }
}
