package io.testloom.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Deep links such as /projects/123/tests are app routes: serve the single-page app and let it route. */
@Controller
public class SpaForwarding {

    @GetMapping({"/", "/login", "/register", "/settings", "/projects/{id}", "/projects/{id}/{station}"})
    public String app() {
        return "forward:/index.html";
    }
}
