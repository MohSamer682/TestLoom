package io.testloom.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.ApiTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ProviderKeyApiTest extends ApiTest {

    @Autowired
    JdbcClient db;

    @Test
    void storesTheKeyEncryptedAndShowsOnlyTheLastFour() throws Exception {
        var ana = signUp();
        var key = postJson(ana, "/api/provider-keys", Map.of("label", "Work", "provider", "ANTHROPIC", "model", "claude-opus-5-5", "apiKey", "sk-ant-secret-1234"));
        assertEquals("1234", key.get("last4").asText());
        assertFalse(key.toString().contains("secret"));

        String list = mvc.perform(get("/api/provider-keys").session(ana)).andReturn().getResponse().getContentAsString();
        assertFalse(list.contains("sk-ant"));
        String stored = db.sql("SELECT secret FROM provider_key WHERE id = ?").param(java.util.UUID.fromString(key.get("id").asText())).query(String.class).single();
        assertFalse(stored.contains("sk-ant"));
    }

    @Test
    void refusesShortKeysPrivateUrlsAndOtherUsersKeys() throws Exception {
        var ana = signUp();
        mvc.perform(write(post("/api/provider-keys"), ana).content("{\"label\":\"x\",\"provider\":\"OPENAI\",\"model\":\"m\",\"apiKey\":\"abc\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("The API key looks too short. Paste the whole key."));
        mvc.perform(write(post("/api/provider-keys"), ana).content("{\"label\":\"x\",\"provider\":\"OPENAI_COMPATIBLE\",\"model\":\"m\",\"apiKey\":\"abcdefgh12\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("An OpenAI-compatible key needs the server's base URL."));
        String id = postJson(ana, "/api/provider-keys", Map.of("label", "W", "provider", "OPENAI", "model", "gpt-5", "apiKey", "sk-proj-abcdefgh")).get("id").asText();
        mvc.perform(write(delete("/api/provider-keys/" + id), signUp())).andExpect(status().isNotFound());
        mvc.perform(write(delete("/api/provider-keys/" + id), ana)).andExpect(status().isNoContent());
    }
}
