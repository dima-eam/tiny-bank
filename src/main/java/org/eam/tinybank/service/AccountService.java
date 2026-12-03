package org.eam.tinybank.service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.function.Function;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.eam.tinybank.api.AmountValidateSupport;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.DepositRequest;
import org.eam.tinybank.api.TransferRequest;
import org.eam.tinybank.api.UserValidateSupport;
import org.eam.tinybank.api.WithdrawRequest;
import org.eam.tinybank.domain.AccountEntity;
import org.eam.tinybank.domain.HistoryEntity;
import org.eam.tinybank.domain.UserEntity;
import org.eam.tinybank.repository.AccountRepository;
import org.eam.tinybank.repository.HistoryRepository;
import org.eam.tinybank.repository.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encapsulates validation and conversion logic for account management operations and calls data access layer. Account
 * operations are only allowed for existing and active users, so every method has a check, and also amount is checked
 * whether needed.
 * <p>
 * NOTE that email is not validated here.
 */
@Component
@AllArgsConstructor
@Slf4j
public class AccountService {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final HistoryRepository historyRepository;

    /**
     * Checks if an account exists and create one if it doesn't.
     */
    public ApiResponse created(@NonNull CreateAccountRequest request) {
        log.info("Creating account: email={}", request.email());

        return invalidUser(request)
            .orElseGet(() -> created(request.email()));
    }

    @Transactional
    public ApiResponse deposited(@NonNull DepositRequest request) {
        return invalidAmount(request)
            .or(() -> invalidUser(request))
            .orElseGet(() -> updateInTransaction(request.email(),
                                                 a -> Optional.empty(),
                                                 a -> a.deposited(request.amount()),
                                                 a -> {
                                                     historyRepository.save(
                                                         HistoryEntity.deposit(a.getEmail(), request.amount()));
                                                     return ApiResponse.deposited(a.getBalance());
                                                 }));
    }

    @Transactional
    public ApiResponse withdrawn(@NonNull WithdrawRequest request) {
        return invalidAmount(request)
            .or(() -> invalidUser(request))
            .orElseGet(() -> updateInTransaction(request.email(),
                                                 a -> a.canWithdraw(request.amount())
                                                     ? Optional.empty()
                                                     : Optional.of(ApiResponse.insufficientFunds(a.getEmail())),
                                                 a -> a.withdrawed(request.amount()),
                                                 a -> {
                                                     historyRepository.save(
                                                         HistoryEntity.withdraw(a.getEmail(), request.amount()));
                                                     return ApiResponse.withdrawed(a.getBalance());
                                                 }));
    }

    @Transactional
    public ApiResponse transferred(@NonNull TransferRequest request) {
        return invalidAmount(request)
            .or(() -> sameAccount(request))
            .or(() -> invalidUser(request))
            .orElseGet(() -> transferred(request.emailFrom(), request.emailTo(), request.amount()));
    }

    public ApiResponse balance(@NonNull String email) {
        return invalidUser(email)
            .orElseGet(() -> accountRepository.findById(email)
                .map(a -> ApiResponse.balance(a.getBalance()))
                .orElseGet(() -> ApiResponse.accountNotFound(email)));
    }

    public ApiResponse history(@NonNull String email) {
        return invalidUser(email)
            .orElseGet(() -> accountRepository.existsById(email)
                ? ApiResponse.history(historyRepository.findAllByEmail(email))
                : ApiResponse.accountNotFound(email));
    }

    /**
     * The call is idempotent, so no transaction is needed.
     */
    private ApiResponse created(@NonNull String email) {
        if (accountRepository.existsById(email)) {
            return ApiResponse.accountExists();
        } else {
            accountRepository.save(AccountEntity.from(email));
            return ApiResponse.accountCreated();
        }
    }

    private ApiResponse updateInTransaction(String email,
                                            Function<AccountEntity, Optional<ApiResponse>> check,
                                            Function<AccountEntity, AccountEntity> update,
                                            Function<AccountEntity, ApiResponse> response) {
        return accountRepository.findForUpdateByEmail(email)
            .map(a -> check.apply(a)
                .orElseGet(() -> response.apply(accountRepository.save(update.apply(a)))))
            .orElseGet(() -> ApiResponse.accountNotFound(email));
    }

    /**
     * Covers all invariants: when any account does not exist, when sender account has insufficient funds, and when
     * withdrawal is possible. To avoid deadlocks, locking order is always the same, based on emails comparison for
     * simplicity, so the method does not look very pretty.
     */
    private ApiResponse transferred(@NonNull String emailFrom, @NonNull String emailTo, @NonNull BigDecimal amount) {
        Optional<AccountEntity> from;
        Optional<AccountEntity> to;
        if (emailFrom.compareTo(emailTo) < 0) {
            from = accountRepository.findForUpdateByEmail(emailFrom);
            to = accountRepository.findForUpdateByEmail(emailTo);
        } else {
            to = accountRepository.findForUpdateByEmail(emailTo);
            from = accountRepository.findForUpdateByEmail(emailFrom);
        }

        return to
            .map(aTo -> from.map(aFrom -> aFrom.canWithdraw(amount)
                    ? transferred(aFrom, aTo, amount)
                    : ApiResponse.insufficientFunds(emailFrom))
                .orElseGet(() -> ApiResponse.accountNotFound(emailFrom)))
            .orElseGet(() -> ApiResponse.accountNotFound(emailTo));
    }

    private ApiResponse transferred(AccountEntity aFrom, AccountEntity aTo, @NonNull BigDecimal amount) {
        accountRepository.save(aFrom.withdrawed(amount));
        accountRepository.save(aTo.deposited(amount));
        historyRepository.save(HistoryEntity.transferTo(aFrom.getEmail(), aTo.getEmail(), amount));
        historyRepository.save(HistoryEntity.receiveFrom(aTo.getEmail(), aFrom.getEmail(), amount));

        return ApiResponse.transferred(aFrom.getEmail(), aTo.getEmail());
    }

    private static Optional<ApiResponse> sameAccount(TransferRequest request) {
        return request.sameAccount() ? Optional.of(ApiResponse.sameAccount(request.emailFrom())) : Optional.empty();
    }

    private static Optional<ApiResponse> invalidAmount(AmountValidateSupport request) {
        return request.validAmount() ? Optional.empty() : Optional.of(ApiResponse.invalidAmount(request.amount()));
    }

    /**
     * Checks all given emails and returns the first error found.
     */
    private Optional<ApiResponse> invalidUser(UserValidateSupport request) {
        return request.emailsToCheck()
            .stream()
            .map(this::invalidUser)
            .filter(Optional::isPresent)
            .map(Optional::get)
            .findFirst();
    }

    /**
     * Checks user profile by email. If the profile is not found or inactive, it returns a corresponding response.
     */
    private Optional<ApiResponse> invalidUser(String email) {
        var user = userRepository.findById(email);
        var response = user.isEmpty() ? ApiResponse.userNotFound(email)
            : user.filter(UserEntity::inactive).map(u -> ApiResponse.inactive()).orElse(null);

        return Optional.ofNullable(response);
    }

}