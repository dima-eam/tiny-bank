package org.eam.tinybank.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import org.apache.commons.lang3.RandomStringUtils;
import org.eam.tinybank.AbstractPostgresTest;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.DepositRequest;
import org.eam.tinybank.api.TransferRequest;
import org.eam.tinybank.api.WithdrawRequest;
import org.eam.tinybank.repository.AccountRepository;
import org.eam.tinybank.repository.HistoryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Checks that an account change is rolled back when saving its history fails, because the history is saved in the same
 * transaction, see {@code HistoryListener}. The failing save inserts the history record first, so the tests also check
 * that the record is rolled back.
 */
class HistoryRollbackTest extends AbstractPostgresTest {

    private static final BigDecimal INITIAL = new BigDecimal("10.00"); // also check the scale

    @MockitoSpyBean
    private HistoryRepository historyRepository;
    @Autowired
    private UserService userService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldRollBackDepositWhenHistoryFails() {
        var email = createAccount(INITIAL);
        doAnswer(savedThenFailed()).when(historyRepository).save(any());

        assertThrows(HistoryFailure.class, () -> accountService.deposited(new DepositRequest(email, BigDecimal.ONE)));

        assertEquals(INITIAL, balance(email));
        assertEquals(1, historyCount(email));
    }

    @Test
    void shouldRollBackWithdrawWhenHistoryFails() {
        var email = createAccount(INITIAL);
        doAnswer(savedThenFailed()).when(historyRepository).save(any());

        assertThrows(HistoryFailure.class, () -> accountService.withdrawn(new WithdrawRequest(email, BigDecimal.ONE)));

        assertEquals(INITIAL, balance(email));
        assertEquals(1, historyCount(email));
    }

    /**
     * The history of the sender is saved, and the history of the recipient fails, so both accounts must be rolled back.
     */
    @Test
    void shouldRollBackTransferWhenHistoryFails() {
        var emailFrom = createAccount(INITIAL);
        var emailTo = createAccount(BigDecimal.ZERO);
        doAnswer(saved()).doAnswer(savedThenFailed()).when(historyRepository).save(any());

        assertThrows(HistoryFailure.class,
                     () -> accountService.transferred(new TransferRequest(emailFrom, emailTo, BigDecimal.ONE)));

        assertEquals(INITIAL, balance(emailFrom));
        assertEquals(new BigDecimal("0.00"), balance(emailTo));
        assertEquals(1, historyCount(emailFrom));
        assertEquals(0, historyCount(emailTo));
    }

    /**
     * Saves the history record with the real repository. The repository is an interface behind a JDK proxy, so Mockito
     * cannot call its real method, and Spring makes the spy pass calls to the real bean with the default answer.
     */
    private Answer<?> saved() {
        return mockingDetails(historyRepository).getMockCreationSettings().getDefaultAnswer();
    }

    /**
     * Saves the history record, then fails, as if something went wrong after the insert. Hibernate inserts history on
     * flush, because ids come from a sequence, so the answer flushes to send the account update and the insert to the
     * database before it fails.
     */
    private Answer<?> savedThenFailed() {
        var saved = saved();
        return invocation -> {
            saved.answer(invocation);
            entityManager.flush();

            throw new HistoryFailure();
        };
    }

    /**
     * Creates a user and an account with the given balance, and returns the email.
     */
    private String createAccount(BigDecimal amount) {
        var email = RandomStringUtils.insecure().nextAlphabetic(10) + "@test.com";
        userService.created(new CreateUserRequest("test", "test", email));
        accountService.created(new CreateAccountRequest(email));
        if (amount.signum() > 0) {
            accountService.deposited(new DepositRequest(email, amount));
        }

        return email;
    }

    private BigDecimal balance(String email) {
        return accountRepository.findById(email).orElseThrow().getBalance();
    }

    private int historyCount(String email) {
        return historyRepository.findAllByEmail(email).size();
    }

    /**
     * Thrown by the history save, so the tests can tell it from other errors.
     */
    private static class HistoryFailure extends RuntimeException {

    }

}