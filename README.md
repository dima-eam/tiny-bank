# Tiny Bank

Simple bank REST API.

From a functional perspective, the following features are implemented:

1. Creation and deactivation of users.
2. Ability for users to deposit/withdraw money from their accounts.
3. Ability for users to transfer money to another user's account.
4. View account balance.
5. View transaction history.

From a technical perspective:

1. Functional web application that can be run locally.
2. The application uses an in-memory H2 database, or persistent PostgreSQL database.
3. The database schema is created by Flyway migrations in [db/migration](src/main/resources/db/migration), and
   Hibernate only checks that the entities match it.
4. HTTPS with mutual TLS, and role-based access with OAuth2 tokens from Keycloak, see [Security](#security).

## API Reference

The current implementation manages two domains: user and account. Each user may have only one account (for simplicity’s
sake), and both the user and their account are identified by email. That is, even in the case of transfer, only emails
are needed. To start making operations with an account, each user must create a user profile first and an account
second. This was done to avoid potential problems when creating both atomically.

### User API

The current implementation has three endpoints, allowing user creation, editing and deactivation (but no reactivation).

1. `/api/user/create` - register user in the system, using their email as primary identifier. If email is already used
   or invalid, returns a specific message (even for a deactivated user).
2. `/api/user/edit` - changes first and last name of the user, but not the email or status.
3. `/api/user/deactivate` - deactivates user record, but does not delete it. All following operations with the user
   account are declined.

User changes are protected by optimistic locking (`@Version`): if two requests change the same user at the same time,
the one that commits second gets 409 CONFLICT and can be repeated, instead of overwriting the first one.

### Account API

The current implementation has six endpoints, allowing account management, getting current state, and moving funds.

1. `/api/account/create` - register user account in the system, using their email as primary identifier. If email is
   already used, returns a specific message.
2. `/api/account/deposit` - increase account balance, and return current value, or error message if amount is invalid.
3. `/api/account/withdraw` - decrease account balance, and return current value, or error message if amount is invalid
   or an account has insufficient funds.
4. `/api/account/transfer` - withdraw from one account and deposit to another one. If the amount is invalid or the
   account has insufficient funds, returns a specific message.
5. `/api/account/balance` - returns account balance, or error if user is inactive, or an account does not exist.
6. `/api/account/history` - returns account history of transactions, **not paginated**, or error if user is inactive, or
   the account does not exist.

Deposit, withdraw and transfer require an `Idempotency-Key` header. A client creates a new key, e.g. a UUID, for each
operation, and sends the same key when it retries the operation, e.g. after a timeout. The first request with a key
runs the operation and saves its response, even a failed one; a retry gets the saved response and moves no money. A
retry with a different request body gets 400 BAD REQUEST. Keys never expire. The header is required, because
without it the server can't tell a retry from a new operation with the same amount.

## Security

A caller needs both a client certificate, checked by TLS, and a bearer token, checked by Spring Security.

### TLS

1. The app serves HTTPS only, on port 8443.
2. Mutual TLS: every caller must present a client certificate signed by the local CA, otherwise the TLS handshake
   fails (`server.ssl.client-auth=need`).
3. [gen-jks.sh](docker/gen-jks.sh) generates the local CA and JKS stores into `docker/jks`. The folder holds private
   keys, so it is git-ignored. Each run creates a new CA, so stores from an earlier run stop working.

| Alias       | Kind   | Used by                                        |
|-------------|--------|------------------------------------------------|
| `localhost` | server | the app run locally                            |
| `tiny-bank` | server | the app as a docker service (`docker` profile) |
| `it`        | client | integration tests and manual calls             |

A server certificate is valid only for server authentication, and a client certificate only for client
authentication. The store password is `localtest`, or `STORE_PASSWORD` if set both when generating and running.

### Authentication

1. Every endpoint, except `/error`, requires a JWT bearer token, otherwise returns 401 UNAUTHORIZED.
2. Keycloak in [docker-compose.yml](docker/docker-compose.yml) issues the tokens: realm `local`, imported from
   [realm-local.json](docker/realm-local.json), issuer `http://localhost:8081/realms/local`. Admin console is
   http://localhost:8081, user `admin`, password `admin`.
3. The token's `azp` claim must be `tiny-bank` (`application.audience` config), so tokens issued to other clients are
   rejected.
4. Roles come from the token's `roles` claim, see
   [JwtAuthorityConverter](src/main/java/org/eam/tinybank/security/JwtAuthorityConverter.java). A token without it
   gets 401 UNAUTHORIZED.

### Roles

| Endpoint                                 | Role    |
|------------------------------------------|---------|
| `/api/user/create`                       | `USER`  |
| `/api/user/edit`, `/api/user/deactivate` | `ADMIN` |
| `/api/account/*`                         | `USER`  |
| `/api/chat/*`                            | `USER`  |

A call without the role gets 403 FORBIDDEN. The local realm has two users:

| User          | Password           | Role    |
|---------------|--------------------|---------|
| `local-user`  | `Copper-Ledger-17` | `USER`  |
| `local-admin` | `Granite-Vault-42` | `ADMIN` |

Keycloak imports the realm only when it does not exist yet, so after changing
[realm-local.json](docker/realm-local.json) recreate the container: `docker compose -f docker/docker-compose.yml up -d
--force-recreate keycloak`.

Roles are checked, but ownership is not: the email in a request is not tied to the Keycloak user, so any `USER` can
act on any account.

## How to Run

> First, make sure that you have JDK 21 installed, and both JAVA_HOME and runtime java point to Java 21.
>
> Second, if using non-standard Docker env (e.g. Colima), you'll need to set the DOCKER_HOST env variable:
>
> export DOCKER_HOST="unix:///Users/<youruser>/.colima/default/docker.sock"

Generate the TLS stores (needs bash, `keytool` and `openssl`) and start Keycloak:

```
./docker/gen-jks.sh
docker compose -f docker/docker-compose.yml up -d keycloak
```

To build a "fat JAR" one can simply run Maven Wrapper from the project root directory:

```
./mvnw clean package
```

After a successful build, the JAR is stored in _the target folder_ and can be run from terminal using

```
java -jar target/tiny-bank-0.0.3-SNAPSHOT.jar
```

To stop the app use Ctrl+C, as for any other console program.
Another way to launch the app is to simply run
[TinyBankApplication](src/main/java/org/eam/tinybank/TinyBankApplication.java) from the IDE.

## How to Test

Having an application up and running, one can send JSON requests to the service endpoints because the current
implementation has no Swagger or similar tools. Each request needs the `it` client certificate and a token.

Convert the `it` keystore to PKCS12, which curl reads, and get a token for `local-user`:

```
keytool -importkeystore -srckeystore docker/jks/it.keystore.jks -srcstorepass localtest -srcalias it \
  -destkeystore docker/jks/it.p12 -deststoretype PKCS12 -deststorepass localtest
TOKEN=$(curl -s http://localhost:8081/realms/local/protocol/openid-connect/token \
  -d grant_type=password -d client_id=tiny-bank -d client_secret=tiny-bank-local-secret \
  -d username=local-user -d password=Copper-Ledger-17 | jq -r .access_token)
```

Then call the app:

```
curl --cacert docker/jks/ca.crt --cert-type P12 --cert docker/jks/it.p12:localtest \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"firstname": "test", "lastname": "test", "email": "test@test.com"}' \
  https://localhost:8443/api/user/create
```

MockMvc tests need neither Keycloak nor the stores: they replace the JWT decoder with a mock and run as mock users.
[TinyBankThroughputIT](src/test/java/org/eam/tinybank/integration/TinyBankThroughputIT.java) calls the running app
with the `it` certificate and a `local-user` token from Keycloak.

## Implementation Details

Java version is 21, using Java optionals and lambda functions, records and ConcurrentHashMap as storage. Frameworks and
libraries used are Spring Boot and Web, Spring Test, Lombok. The build tool is Maven, provided as a wrapper instance
along with the code.
Implementation has the following assumptions:

1. By default, uses in-memory H2 storage with transaction support. To run with Postgres as DB, use `postgres` or
   `docker` Spring profiles, depending on running locally or in Docker.
2. There are no complex input validations.
3. Bank users have no passwords of their own: callers log in to Keycloak, and their tokens are not tied to bank users.
4. REST endpoint calls are synchronous.
5. String messages are hardcoded in place.
6. Logging is limited to a few classes.
7. There are no real integration tests, only MockMvc ones.
8. History endpoint does not paginate results.
9. There are no Swagger or similar tools to ease testing.
10. History is written with Spring Data domain events: account methods add history records, the repository publishes
    them on save, and [HistoryListener](src/main/java/org/eam/tinybank/repository/HistoryListener.java) saves them in
    the same transaction, see [WithHistory](src/main/java/org/eam/tinybank/domain/WithHistory.java).
11. History ids come from a sequence, not an identity column, so Hibernate can insert history in JDBC batches, e.g. a
    transfer sends its two history records in one batch. With identity, the database assigns the id on insert, so
    Hibernate inserts each record at once to read its id. Hibernate takes 50 ids per sequence call, so ids have gaps
    after a restart. The [V3 migration](src/main/java/db/migration/V3__history_sequence.java) is written in Java,
    because the sequence must start after the existing ids, and plain SQL cannot do it on both H2 and PostgreSQL.

## TODOs

### AI

1. Migrate AI chat memory to the Spring AI Session API. Since Spring AI 2.1.0, the chat memory API used in
   [AiConfiguration](src/main/java/org/eam/tinybank/config/AiConfiguration.java) and
   [ChatController](src/main/java/org/eam/tinybank/controller/ChatController.java) (`ChatMemory`,
   `MessageWindowChatMemory`, `MessageChatMemoryAdvisor`, `JdbcChatMemoryRepository`) is deprecated for removal in
   3.0.0. The replacements are `SessionAdvisors` / `SessionMemoryAdvisor` from `spring-ai-session-advisor` and
   `JdbcSessionRepository` from `spring-ai-session-jdbc`. This is a redesign rather than a version bump: the session
   repository keeps history in its own tables (`AI_SESSION`, `AI_SESSION_INDEX`, `AI_SESSION_EVENT`) instead of
   `SPRING_AI_CHAT_MEMORY`, so existing chat history does not carry over, and the conversation id handling in
   `ChatController` needs to be revisited.

### API

1. Paginate the history endpoint, and add a sample web page. Keyset pagination for history with an (email, created_at
   DESC, id) index.
2. Add Swagger/OpenAPI annotations to ease testing.
3. Make the REST endpoint calls asynchronous with Reactor, and add a backpressure test.

### Security

1. Ownership: a `USER` can act only on bank users they own.
   - Flyway migration adds `owner_id` to `users`. `/api/user/create` stores the token's `sub` there: the Keycloak
     user id, which unlike email never changes.
   - `AccountService` and `UserService` compare the caller's `sub` with the owner, next to the `invalidUser` checks,
     in the same transaction, so there is no extra query and no gap between the check and the operation.
   - Deposit, withdraw, balance, history and chat history need the caller to own the email. Transfer needs only the
     sender's account to be the caller's. `ADMIN` skips the check.
   - A new `ApiResponse` status mapped to 403 FORBIDDEN. Alternative: "User not found", so callers cannot probe which
     emails exist, but harder to debug.
   - Existing users have no owner, so only `ADMIN` reaches them until they are claimed or migrated.
   - Not the token's `email` claim: it would limit each Keycloak user to one bank email, and break the throughput
     and MockMvc tests, which create many random emails as one user.
2. Share one email validator between user creation and chat history: `CreateUserRequest` accepts emails that
   `ChatService.sanitized` rejects.

### Persistence and transactions

1. Schema hardening as further Flyway migrations: `NUMERIC(19,4)` money, `CHECK (balance >= 0)`, foreign keys,
   `timestamptz`.
2. Tune the connection pool for the `docker` profile
   ([application-docker.properties](src/main/resources/application-docker.properties)).
3. Several accounts per user: user → accounts relation with a foreign key, and an endpoint listing users with their
   accounts that avoids N+1 queries.
4. Account statement endpoint: per-type totals and a running balance for a date range, written as plain SQL with
   `JdbcClient` and returned as a DTO projection.
5. `WHERE` vs `HAVING` on history grouped by account:
    - `WHERE` wins: totals of a single account. The account filter works in both clauses, but `WHERE` uses the index
      and groups only that account's rows, while `HAVING` groups the whole table first; compare the `EXPLAIN` plans.
    - `HAVING` wins: accounts with more than N operations. A filter on an aggregate can't be written in `WHERE` at all.
6. History search with optional filters (type, amount range, date range) built as a dynamic query.
7. Audit log of failed operations that survives the business transaction rollback (`REQUIRES_NEW`).
8. Created/updated timestamps on entities via JPA auditing, replacing the epoch `Long` in history.
9. Repository tests against PostgreSQL in Testcontainers instead of H2, asserting the number of executed queries.

### Performance

1. Compare history table performance with and without an index
   ([HistoryEntity](src/main/java/org/eam/tinybank/domain/HistoryEntity.java)).
2. Create an alternative user repository implementation using a query language, and compare performance using Docker
   for both DB and service ([UserRepository](src/main/java/org/eam/tinybank/repository/UserRepository.java)).
3. Send deposit/withdraw/balance requests from multiple threads in the throughput test
   ([TinyBankThroughputIT](src/test/java/org/eam/tinybank/integration/TinyBankThroughputIT.java)).

### Architecture and code

1. Evolve history into a separate microservice with Kafka
   ([HistoryEntity](src/main/java/org/eam/tinybank/domain/HistoryEntity.java)).
2. Move `@EnableJpaRepositories` and `@EnableTransactionManagement` from
   [TinyBankApplication](src/main/java/org/eam/tinybank/TinyBankApplication.java) to a configuration class, when one
   is created.
3. Simplify `invalidUser` in [AccountService](src/main/java/org/eam/tinybank/service/AccountService.java), if possible.
4. Add an anonymous status for accounts created by the AI assistant
   ([AccountTool](src/main/java/org/eam/tinybank/tool/AccountTool.java) `createAnonymousAccount`).
5. Add metrics ([pom.xml](pom.xml)).
6. Add real integration tests that run against a started service and database, not only MockMvc ones, akin to existing
   throughput test.

### Bugfix

1. History lookup by the AI assistant always finds nothing: the `QuestionAnswerAdvisor` in
   [AiConfiguration](src/main/java/org/eam/tinybank/config/AiConfiguration.java) searches the `history_vector`
   table, but nothing in the code writes account history to the vector store.
