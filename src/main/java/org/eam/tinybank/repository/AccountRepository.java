package org.eam.tinybank.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import lombok.NonNull;
import org.eam.tinybank.domain.AccountEntity;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AccountRepository extends CrudRepository<AccountEntity, String> {

    /**
     * Locks the account row until the transaction ends, so concurrent updates of the same account wait for each other
     * instead of losing updates or deadlocking (FOR UPDATE, on PostgreSQL FOR NO KEY UPDATE). Reads without a lock,
     * such as {@link #findById} for balance, are not blocked. Pessimistic read (FOR SHARE) lets several transactions
     * lock the row at once, so when two of them then update it, each waits for the other and PostgreSQL aborts one of
     * them as a deadlock.
     * <p>
     * An alternative for modifying transactions, such as deposit, is a modifying query that changes the balance in the
     * query itself, and checks it in the WHERE clause for withdrawal. Optimistic locking takes no lock, but requires a
     * version column and retries when the version has changed.
     * <p>
     * NOTE that this method must be called in the same transaction as the update, and the transaction must not be
     * read-only, because PostgreSQL does not allow row locks there.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @NonNull
    Optional<AccountEntity> findForUpdateByEmail(@NonNull String email);

}