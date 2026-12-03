package org.eam.tinybank.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import com.google.common.util.concurrent.Uninterruptibles;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.apache.commons.lang3.RandomStringUtils;
import org.eam.tinybank.AbstractPostgresTest;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.api.DepositRequest;
import org.eam.tinybank.api.TransferRequest;
import org.eam.tinybank.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Tests concurrent account operations on PostgreSQL, because H2 locks rows differently and does not reproduce
 * deadlocks.
 */
class AccountServiceConcurrencyTest extends AbstractPostgresTest {

    private static final int THREADS = 4;
    private static final int OPERATIONS_PER_THREAD = 4;

    @Autowired
    private UserService userService;
    @Autowired
    private AccountService accountService;
    @Autowired
    private JdbcClient jdbcClient;
    @MockitoSpyBean
    private UserRepository userRepository;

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

        assertThat(failures).isEmpty();
        assertThat(balance(email)).isEqualByComparingTo(BigDecimal.valueOf(THREADS * OPERATIONS_PER_THREAD));
    }

    /**
     * Checks that concurrent withdrawals and deposits of two accounts do not cause a deadlock (locking order) and
     * result in correct balances on both accounts. Achieved with predictable number of operations per account for fixed
     * sum.
     */
    @Test
    void shouldTransferConcurrently() {
        var initial = BigDecimal.valueOf(100);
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

        assertThat(failures).isEmpty();
        assertThat(balance(email1)).isEqualByComparingTo(initial);
        assertThat(balance(email2)).isEqualByComparingTo(initial);
    }

    /**
     * Checks that a deposit is declined if the user is deactivated after the deposit checked the user, but before it
     * locked the account. The deposit is paused at that point, like a slow thread, while the user is deactivated.
     * <p>
     * If deactivation has to wait for the deposit instead, the deposit may succeed, because it happened first.
     */
    @Test
    void shouldDeclineDepositWhenUserDeactivatedDuringDeposit() throws Exception {
        var email = createAccount(BigDecimal.ZERO);
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        // The repository is an interface, so the spy delegates to the real repository in its default answer
        var realRepository = mockingDetails(userRepository).getMockCreationSettings().getDefaultAnswer();
        // Only the first call, made by the deposit, pauses after reading the user. Deactivation reads it without pause.
        doAnswer(invocation -> {
            var user = realRepository.answer(invocation);
            paused.countDown();
            assertThat(resume.await(10, TimeUnit.SECONDS)).isTrue();

            return user;
        }).doAnswer(realRepository).when(userRepository).findById(email);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var deposit = executor.submit(() -> accountService.deposited(new DepositRequest(email, BigDecimal.ONE)));
            assertThat(paused.await(10, TimeUnit.SECONDS)).isTrue();
            var deactivate = executor.submit(() -> userService.deactivated(email));
            awaitUntil(() -> deactivate.isDone() || lockWaits() == 1);
            var deactivatedFirst = deactivate.isDone();
            resume.countDown();

            assertThat(deactivate.get().message()).isEqualTo(ApiResponse.deactivated().message());
            if (deactivatedFirst) {
                assertThat(deposit.get().message()).isEqualTo(ApiResponse.inactive().message());
                assertThat(balance(email)).isEqualByComparingTo(BigDecimal.ZERO);
            }
        }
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

    /**
     * Counts database sessions that wait for a lock held by another transaction.
     */
    private long lockWaits() {
        return jdbcClient.sql("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'")
            .query(Long.class)
            .single();
    }

    /**
     * Checks the condition every 10 ms, and fails after 10 seconds, so a broken test does not hang.
     */
    private static void awaitUntil(BooleanSupplier condition) {
        var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met in 10 seconds");
            }
            Uninterruptibles.sleepUninterruptibly(Duration.ofMillis(10));
        }
    }

    private BigDecimal balance(String email) {
        return jdbcClient.sql("SELECT balance FROM account_entity WHERE email = ?")
            .param(email)
            .query(BigDecimal.class)
            .single();
    }

}
