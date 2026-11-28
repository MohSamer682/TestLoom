package io.testloom.config;

import io.testloom.core.security.SecretCipher;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoreBeans {

    /** Fails at startup, with instructions, when the master key is missing or malformed. */
    @Bean
    SecretCipher secretCipher(TestLoomProperties properties) {
        return SecretCipher.fromBase64(properties.masterKey());
    }

    @Bean
    HttpClient llmHttpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** Pipeline runs wait on the network most of the time, so each gets its own virtual thread. */
    @Bean(destroyMethod = "shutdown")
    ExecutorService runExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
