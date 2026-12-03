package org.career.navigator;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {
    private final org.career.navigator.service.AccountService accounts = new org.career.navigator.service.AccountService(null, null, null);

    @Test
    void correctPasswordIsValid() {
        String hash =
                accounts.hashPassword("12345678");

        boolean result =
                accounts.checkPassword(
                        "12345678",
                        hash
                );

        assertTrue(result);
    }

    @Test
    void wrongPasswordIsInvalid() {
        String hash =
                accounts.hashPassword("12345678");

        boolean result =
                accounts.checkPassword(
                        "wrongpassword",
                        hash
                );

        assertFalse(result);
    }

    @Test
    void samePasswordsHaveDifferentHashes() {
        String first =
                accounts.hashPassword("12345678");

        String second =
                accounts.hashPassword("12345678");

        assertNotEquals(first, second);
    }
}
