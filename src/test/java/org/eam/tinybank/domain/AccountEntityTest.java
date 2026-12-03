package org.eam.tinybank.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AccountEntityTest {

    @Test
    void shouldAllowWithdrawingUpToFullBalance() {
        var account = AccountEntity.from("user@test.com").deposited(BigDecimal.TEN);

        assertTrue(account.canWithdraw(BigDecimal.ONE));
        assertTrue(account.canWithdraw(BigDecimal.TEN));
        assertTrue(account.canWithdraw(new BigDecimal("10.00")));
        assertFalse(account.canWithdraw(new BigDecimal("10.01")));
    }

}
