-- Saves the response of each request sent with an Idempotency-Key header, so a retry with the same key gets the saved
-- response instead of moving money twice. The primary key is the unique constraint that lets only one request with a
-- given key run. Keys are global, not per account, and never expire.

CREATE TABLE IDEMPOTENT_REQUEST
(
    IDEMPOTENCY_KEY VARCHAR(255)             NOT NULL PRIMARY KEY,
    -- SHA-256 of the request type and body, to decline the same key sent with a different request
    REQUEST_HASH    VARCHAR(64)              NOT NULL,
    -- ApiResponse as JSON. It is NULL only inside the transaction that inserted the key, because the key is inserted
    -- before the operation runs and the response is saved after it, and both are committed together.
    RESPONSE        VARCHAR(4000),
    CREATED_AT      TIMESTAMP WITH TIME ZONE NOT NULL
);