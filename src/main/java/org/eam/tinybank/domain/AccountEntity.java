package org.eam.tinybank.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * Represents a user account, identified by email. Holds current balance, and the history record of the change that is
 * not saved yet, see {@link WithHistory}.
 * <p>
 * NOTE that every change of the balance must create the new account with {@code changed}, which requires a history
 * record. A change method that calls the constructor directly saves the change without history, and nothing reports it,
 * see {@link WithHistory#history()}.
 */
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
@EqualsAndHashCode
public class AccountEntity implements WithHistory {

    @Id
    @NonNull
    private String email;
    @NonNull
    private BigDecimal balance;
    /**
     * The field is transient, so JPA does not store it, and Lombok leaves it out of equals and hashCode.
     */
    @Getter(AccessLevel.NONE)
    private transient HistoryEntity history;

    /**
     * Creates a user account record from the given email, with zero balance.
     */
    public static AccountEntity from(String email) {
        return new AccountEntity(email, BigDecimal.ZERO, null);
    }

    public AccountEntity deposited(@NonNull BigDecimal amount) {
        return changed(balance.add(amount), HistoryEntity.deposit(email, amount));
    }

    public AccountEntity withdrawed(@NonNull BigDecimal amount) {
        return changed(balance.subtract(amount), HistoryEntity.withdraw(email, amount));
    }

    public AccountEntity transferredTo(@NonNull String emailTo, @NonNull BigDecimal amount) {
        return changed(balance.subtract(amount), HistoryEntity.transferTo(email, emailTo, amount));
    }

    public AccountEntity receivedFrom(@NonNull String emailFrom, @NonNull BigDecimal amount) {
        return changed(balance.add(amount), HistoryEntity.receiveFrom(email, emailFrom, amount));
    }

    public boolean canWithdraw(@NonNull BigDecimal amount) {
        return balance.subtract(amount).compareTo(BigDecimal.ZERO) >= 0;
    }

    @Override
    public HistoryEntity history() {
        return history;
    }

    /**
     * Creates the account with the new balance and the history record of this change. An account holds one record, so
     * changing an account that already has one fails, e.g. chained {@code deposited(a).withdrawed(b)}, because only the
     * last record would be saved. The same happens when the account passed to save is changed again, because the record
     * is not cleared after save; change the account that save returns instead.
     */
    private AccountEntity changed(@NonNull BigDecimal newBalance, @NonNull HistoryEntity history) {
        if (this.history != null) {
            throw new IllegalStateException(
                "Account already has a history record, change the account returned by save instead");
        }

        return new AccountEntity(email, newBalance, history);
    }

}