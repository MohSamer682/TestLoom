package io.testloom.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void roundTripsASecret() {
        var cipher = SecretCipher.fromBase64(KEY);
        assertEquals("sk-test-1234", cipher.decrypt(cipher.encrypt("sk-test-1234")));
    }

    @Test
    void neverProducesTheSameCiphertextTwice() {
        var cipher = SecretCipher.fromBase64(KEY);
        assertNotEquals(cipher.encrypt("same"), cipher.encrypt("same"));
    }

    @Test
    void neverContainsThePlainText() {
        assertFalse(SecretCipher.fromBase64(KEY).encrypt("sk-visible-secret").contains("sk-visible"));
    }

    @Test
    void rejectsTamperedCiphertext() {
        var cipher = SecretCipher.fromBase64(KEY);
        String sealed = cipher.encrypt("secret");
        // Alter a character inside the data, not the trailing base64 padding bits a decoder ignores.
        int at = sealed.length() / 2;
        String tampered = sealed.substring(0, at) + (sealed.charAt(at) == 'A' ? 'B' : 'A') + sealed.substring(at + 1);
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
    }

    @Test
    void refusesAMasterKeyOfTheWrongLength() {
        var error = assertThrows(IllegalArgumentException.class, () -> SecretCipher.fromBase64(Base64.getEncoder().encodeToString(new byte[16])));
        assertEquals("TESTLOOM_MASTER_KEY must be 32 bytes, base64-encoded (openssl rand -base64 32).", error.getMessage());
    }
}
