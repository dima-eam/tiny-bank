package org.eam.tinybank.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.apache.commons.lang3.RandomStringUtils;
import org.eam.tinybank.AbstractPostgresTest;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.DepositRequest;
import org.eam.tinybank.api.TransferRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Tests concurrent account operations on PostgreSQL, because H2 locks rows differently and does not reproduce
 * deadlocks.
 */
class AccountServiceConcurrencyTest extends AbstractPostgresTest {

    private static final int THREADS = 4;
    private static final int OPERATIONS_PER_THREAD = 4;
    /**
     * Scale of the balance column: Hibernate creates {@code numeric(38,2)} for {@code BigDecimal} by default. Expected
     * balances have the same scale, so the tests fail if the database returns a balance with a different scale.
     */
    private static final int SCALE = 2;

    @Autowired
    private UserService userService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private IdempotencyService idempotencyService;
    @Autowired
    private JdbcClient jdbcClient;

    /**
     * Checks that concurrent deposits of the same account do not cause a deadlock and result in correct balance.
     */
    @Test
    void shouldDepositConcurrentlyToSameAccount() {
        var email = createAccount(BigDecimal.ZERO);

        var failures = runConcurrently(Collections
                                           .nCopies(THREADS,
                                                    () -> accountService.deposited(new DepositRequest(email,
                                                                                                      BigDecimal.ONE))));

        assertTrue(failures.isEmpty());
        assertEquals(BigDecimal.valueOf(THREADS * OPERATIONS_PER_THREAD).setScale(SCALE, RoundingMode.FLOOR),
                     balance(email));
    }

    /**
     * Checks that concurrent withdrawals and deposits of two accounts do not cause a deadlock (locking order) and
     * result in correct balances on both accounts. Achieved with predictable number of operations per account for fixed
     * sum.
     */
    @Test
    void shouldTransferConcurrently() {
        var initial = BigDecimal.valueOf(100).setScale(SCALE, RoundingMode.FLOOR);
        var email1 = createAccount(initial);
        var email2 = createAccount(initial);

        Supplier<ApiResponse> there = () -> accountService.transferred(new TransferRequest(email1,
                                                                                           email2,
                                                                                           BigDecimal.ONE));
        Supplier<ApiResponse> back = () -> accountService.transferred(new TransferRequest(email2,
                                                                                          email1,
                                                                                          BigDecimal.ONE));
        var failures = runConcurrently(Stream.concat(Collections.nCopies(THREADS / 2, there).stream(),
                                                     Collections.nCopies(THREADS / 2, back).stream())
                                           .toList());

        assertTrue(failures.isEmpty());
        assertEquals(initial, balance(email1));
        assertEquals(initial, balance(email2));
    }

    /**
     * Checks that concurrent retries of a deposit with the same idempotency key deposit once, and all of them get the
     * same response. Retries wait in the key insert until the first request commits.
     */
    @Test
    void shouldDepositOnceForConcurrentRetries() {
        var email = createAccount(BigDecimal.ZERO);
        var key = UUID.randomUUID().toString();
        var request = new DepositRequest(email, BigDecimal.ONE);
        var responses = new ConcurrentLinkedQueue<ApiResponse>();

        var failures = runConcurrently(Collections.nCopies(THREADS, () -> {
            var response = idempotencyService.once(key, request, () -> accountService.deposited(request));
            responses.add(response);
            return response;
        }));

        assertTrue(failures.isEmpty());
        assertEquals(1, Set.copyOf(responses).size());
        assertEquals(BigDecimal.ONE.setScale(SCALE, RoundingMode.FLOOR), balance(email));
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

    /**
     * Runs each operation {@link #OPERATIONS_PER_THREAD} times in a separate thread. Threads start at the same time to
     * update the same rows at once. Returns error responses and exceptions.
     */
    private static List<String> runConcurrently(List<Supplier<ApiResponse>> operations) {
        var failures = new ConcurrentLinkedQueue<String>();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(operations.size())) {
            operations.forEach(operation -> executor.submit(() -> {
                start.await();
                for (int i = 0; i < OPERATIONS_PER_THREAD; i++) {
                    try {
                        var response = operation.get();
                        if (response.statusCode() != HttpStatus.OK) {
                            failures.add(response.message());
                        }
                    } catch (Exception e) {
                        failures.add(e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
                return null;
            }));
            start.countDown();
        }

        return List.copyOf(failures);
    }

    private BigDecimal balance(String email) {
        return jdbcClient.sql("SELECT balance FROM account_entity WHERE email = ?")
            .param(email)
            .query(BigDecimal.class)
            .single();
    }

}
