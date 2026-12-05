package org.eam.tinybank.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    /**
     * Checks that a change creates the history record of its type, with the new balance.
     */
    @Test
    void shouldHaveHistoryRecord() {
        var account = AccountEntity.from("user@test.com")
            .deposited(BigDecimal.TEN);

        assertEquals(OperationType.DEPOSIT, account.history().getType());
        assertEquals(BigDecimal.TEN, account.getBalance());
    }

    /**
     * Checks that an account with a history record cannot be changed again, so no record is lost.
     */
    @Test
    void shouldNotAllowChainedChanges() {
        var account = AccountEntity.from("user@test.com").deposited(BigDecimal.TEN);

        assertThrows(IllegalStateException.class, () -> account.withdrawed(BigDecimal.ONE));
    }

}