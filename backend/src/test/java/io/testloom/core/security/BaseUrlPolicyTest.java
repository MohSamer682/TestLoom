package io.testloom.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class BaseUrlPolicyTest {

    @Test
    void acceptsAPublicHttpsEndpoint() {
        assertEquals("https://93.184.216.34/v1", BaseUrlPolicy.check("https://93.184.216.34/v1/", false).toString());
    }

    @Test
    void refusesLoopbackAndPrivateAddressesByDefault() {
        for (String url : new String[] {"http://127.0.0.1:11434/v1", "http://10.0.0.5/v1", "http://192.168.1.9/v1", "http://169.254.169.254/latest", "http://[::1]/v1"}) {
            var error = assertThrows(IllegalArgumentException.class, () -> BaseUrlPolicy.check(url, false), url);
            assertEquals("This address is on a private network. Set TESTLOOM_ALLOW_PRIVATE_BASE_URLS=true to use a local model server.", error.getMessage());
        }
    }

    @Test
    void allowsPrivateAddressesWhenTheOperatorOptsIn() {
        assertEquals("http://127.0.0.1:11434/v1", BaseUrlPolicy.check("http://127.0.0.1:11434/v1", true).toString());
    }

    @Test
    void refusesOtherSchemes() {
        var error = assertThrows(IllegalArgumentException.class, () -> BaseUrlPolicy.check("file:///etc/passwd", true));
        assertEquals("The base URL must start with http:// or https://.", error.getMessage());
    }
}
