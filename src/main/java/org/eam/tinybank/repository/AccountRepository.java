package org.eam.tinybank.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import lombok.NonNull;
import org.eam.tinybank.domain.AccountEntity;
import org.eam.tinybank.domain.WithHistory;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

/**
 * Extends {@link Repository} instead of {@code CrudRepository} and declares only the CRUD methods that are used, to
 * leave out methods that change rows without writing history, such as {@code deleteById}, see {@link WithHistory}. For
 * the same reason, queries added here must not change rows, e.g. with {@code @Modifying}.
 */
public interface AccountRepository extends Repository<AccountEntity, String> {

    /**
     * Saves the account, then publishes its history record, if any, which is saved in the same transaction.
     */
    @NonNull
    <S extends AccountEntity> S save(@NonNull S account);

    @NonNull
    Optional<AccountEntity> findById(@NonNull String email);

    boolean existsById(@NonNull String email);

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