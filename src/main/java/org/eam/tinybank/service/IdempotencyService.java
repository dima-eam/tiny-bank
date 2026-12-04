package org.eam.tinybank.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.repository.IdempotentRequestRepository;
import org.eam.tinybank.util.Jackson;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs an operation once per idempotency key. A client sends the same key when it retries a request, e.g. after a
 * timeout, when it doesn't know whether the first request was processed. The account row lock prevents lost updates,
 * but not a retry, which would deposit or transfer the money twice.
 * <p>
 * The key is inserted in the same transaction as the operation, before it runs, and the response is saved after it. So
 * either both the key with the response and the balance change are committed, or neither is, and the client can retry.
 * Failed responses, such as insufficient funds, are saved too, so a retry gets the same answer even if the balance has
 * changed since. Exceptions roll everything back, so a retry runs the operation again.
 */
@Component
@AllArgsConstructor
@Slf4j
public class IdempotencyService {

    /**
     * Length of the IDEMPOTENCY_KEY column.
     */
    private static final int MAX_KEY_LENGTH = 255;

    private final IdempotentRequestRepository repository;

    /**
     * Runs the operation, or returns the saved response if the key was used before. The operation's own transaction
     * joins this one.
     */
    @Transactional
    public ApiResponse once(@NonNull String key, @NonNull Object request, @NonNull Supplier<ApiResponse> operation) {
        return invalidKey(key).orElseGet(() -> once(key, hash(request), operation));
    }

    /**
     * Runs the operation if this call inserted the key, otherwise returns the response saved by the first call.
     */
    private ApiResponse once(String key, String requestHash, Supplier<ApiResponse> operation) {
        return repository.inserted(key, requestHash)
            ? saved(key, operation.get())
            : savedBefore(key, requestHash);
    }

    private ApiResponse saved(String key, ApiResponse response) {
        repository.saveResponse(key, response);

        return response;
    }

    /**
     * The key row always exists here: the insert found it, and PostgreSQL waited until it was committed.
     */
    private ApiResponse savedBefore(String key, String requestHash) {
        log.info("Request was already processed: key={}", key);

        return repository.findByKey(key)
            .map(saved -> saved.requestHash().equals(requestHash)
                ? saved.response()
                : ApiResponse.idempotencyKeyReused(key))
            .orElseThrow(() -> new IllegalStateException("Idempotency key is not found after insert: " + key));
    }

    private static Optional<ApiResponse> invalidKey(String key) {
        return key.isBlank() || key.length() > MAX_KEY_LENGTH
            ? Optional.of(ApiResponse.invalidIdempotencyKey(MAX_KEY_LENGTH))
            : Optional.empty();
    }

    /**
     * Hashes the request type with its JSON, so the same body sent to deposit and to withdraw gives different hashes.
     */
    @SneakyThrows
    private static String hash(Object request) {
        var text = request.getClass().getName() + Jackson.asString(request);
        var digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));

        return HexFormat.of().formatHex(digest);
    }

}