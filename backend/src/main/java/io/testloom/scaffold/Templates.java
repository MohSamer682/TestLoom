package io.testloom.scaffold;

import io.testloom.core.model.Framework;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** The fixed part of each automation project: same files every time, so the core layer is always correct. */
@Component
public class Templates {

    public static Set<String> generatedRoots(Framework f) {
        return switch (f) {
            case SELENIUM_JAVA -> Set.of("src/main/java/business/", "src/test/java/tests/", "src/test/resources/data/");
            case CYPRESS_TS -> Set.of("cypress/pages/", "cypress/flows/", "cypress/e2e/", "cypress/fixtures/");
        };
    }

    private final Map<Framework, Map<String, String>> cache = new EnumMap<>(Framework.class);

    public synchronized Map<String, String> files(Framework f) {
        return cache.computeIfAbsent(f, this::load);
    }

    private Map<String, String> load(Framework f) {
        String dir = f == Framework.SELENIUM_JAVA ? "selenium-java" : "cypress-ts";
        try {
            Map<String, String> out = new TreeMap<>();
            String prefix = "scaffold/" + dir + "/";
            for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:" + prefix + "**/*")) {
                if (!r.isReadable()) {
                    continue;
                }
                String url = r.getURL().toString();
                String path = url.substring(url.lastIndexOf(prefix) + prefix.length());
                if (!path.isEmpty() && !path.endsWith("/")) {
                    out.put(path, r.getContentAsString(StandardCharsets.UTF_8));
                }
            }
            if (out.isEmpty()) {
                throw new IllegalStateException("No template files found for " + f);
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
