package data_access.account;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests {@link Pbkdf2PasswordHasher}. A low iteration count keeps the tests fast. */
class Pbkdf2PasswordHasherTest {
    private final Pbkdf2PasswordHasher hasher = new Pbkdf2PasswordHasher(1_000);

    @Test
    void hashDoesNotContainThePassword() {
        String hash = hasher.hash("secret123");

        assertFalse(hash.contains("secret123"));
        assertTrue(hash.startsWith("pbkdf2$1000$"));
    }

    @Test
    void correctPasswordMatches() {
        assertTrue(hasher.matches("secret123", hasher.hash("secret123")));
    }

    @Test
    void wrongPasswordDoesNotMatch() {
        assertFalse(hasher.matches("secret124", hasher.hash("secret123")));
    }

    @Test
    void samePasswordGetsDifferentHashes() {
        assertNotEquals(hasher.hash("secret123"), hasher.hash("secret123"));
    }

    @Test
    void hashFromAnotherIterationCountStillMatches() {
        String hash = new Pbkdf2PasswordHasher(500).hash("secret123");

        assertTrue(hasher.matches("secret123", hash));
    }

    @Test
    void malformedOrMissingHashNeverMatches() {
        assertFalse(hasher.matches("secret123", null));
        assertFalse(hasher.matches(null, hasher.hash("secret123")));
        assertFalse(hasher.matches("secret123", "plain-text"));
        assertFalse(hasher.matches("secret123", "pbkdf2$abc$salt$hash"));
        assertFalse(hasher.matches("secret123", "pbkdf2$0$AAAA$AAAA"));
        assertFalse(hasher.matches("secret123", "pbkdf2$1000$not base64!$AAAA"));
    }

    @Test
    void iterationsMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new Pbkdf2PasswordHasher(0));
    }
}
