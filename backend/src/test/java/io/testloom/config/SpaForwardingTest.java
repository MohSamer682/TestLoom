package io.testloom.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.testloom.support.ApiTest;
import org.junit.jupiter.api.Test;

class SpaForwardingTest extends ApiTest {

    @Test
    void deepLinksServeTheApp() throws Exception {
        for (String path : new String[] {"/", "/login", "/projects/42", "/projects/42/report"}) {
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        }
    }

    @Test
    void policyAllowsTheInlinedFonts() throws Exception {
        // Vite inlines small font files as data: URLs.
        mvc.perform(get("/login")).andExpect(header().string("Content-Security-Policy",
            org.hamcrest.Matchers.containsString("font-src 'self' data:")));
    }

    @Test
    void unknownApiPathsAreNotForwarded() throws Exception {
        mvc.perform(get("/api/nope")).andExpect(result ->
            org.junit.jupiter.api.Assertions.assertNotEquals("/index.html", result.getResponse().getForwardedUrl()));
    }
}
