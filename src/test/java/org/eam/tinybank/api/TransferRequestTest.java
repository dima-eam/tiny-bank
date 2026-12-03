package org.eam.tinybank.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TransferRequestTest {

    @Test
    void shouldDetectSameAccount() {
        var request = new TransferRequest("a@test.com", "a@test.com", BigDecimal.ONE);

        assertTrue(request.sameAccount());
        assertEquals(Set.of("a@test.com"), request.emailsToCheck());
    }

    @Test
    void shouldCheckBothEmails() {
        var request = new TransferRequest("a@test.com", "b@test.com", BigDecimal.ONE);

        assertFalse(request.sameAccount());
        assertEquals(Set.of("a@test.com", "b@test.com"), request.emailsToCheck());
    }

}
