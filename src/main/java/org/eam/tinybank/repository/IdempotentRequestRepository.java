package org.eam.tinybank.repository;

import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.util.Jackson;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Saves requests sent with an idempotency key and their responses, in the IDEMPOTENT_REQUEST table. Uses plain SQL
 * instead of an entity, because JPA has no {@code INSERT … ON CONFLICT}. The statements run in the caller's
 * transaction, the same one that changes the balance.
 */
@Repository
@AllArgsConstructor
public class IdempotentRequestRepository {

    private final JdbcClient jdbcClient;

    /**
     * Inserts the key and returns 'true', or returns 'false' if the key is already saved. Unlike a plain insert, a
     * duplicate key does not throw an exception, so the transaction is not rolled back and can read the saved response.
     * <p>
     * If another transaction has inserted the same key and not committed yet, PostgreSQL waits for it to end. Then this
     * method returns 'false' if that transaction committed, or inserts the key if it rolled back. So two requests with
     * the same key never run at the same time.
     */
    public boolean inserted(@NonNull String key, @NonNull String requestHash) {
        return jdbcClient.sql("""
                                  INSERT INTO IDEMPOTENT_REQUEST (IDEMPOTENCY_KEY, REQUEST_HASH, CREATED_AT)
                                  VALUES (:key, :hash, CURRENT_TIMESTAMP)
                                  ON CONFLICT DO NOTHING""")
            .param("key", key)
            .param("hash", requestHash)
            .update() == 1;
    }

    public void saveResponse(@NonNull String key, @NonNull ApiResponse response) {
        jdbcClient.sql("UPDATE IDEMPOTENT_REQUEST SET RESPONSE = :response WHERE IDEMPOTENCY_KEY = :key")
            .param("response", Jackson.asString(response))
            .param("key", key)
            .update();
    }

    @NonNull
    public Optional<SavedRequest> findByKey(@NonNull String key) {
        return jdbcClient.sql("SELECT REQUEST_HASH, RESPONSE FROM IDEMPOTENT_REQUEST WHERE IDEMPOTENCY_KEY = :key")
            .param("key", key)
            .query((rs, rowNum) -> new SavedRequest(rs.getString("REQUEST_HASH"),
                                                    Jackson.fromString(rs.getString("RESPONSE"), ApiResponse.class)))
            .optional();
    }

    /**
     * Request hash and response saved for an idempotency key.
     */
    public record SavedRequest(@NonNull String requestHash, @NonNull ApiResponse response) {

    }

}