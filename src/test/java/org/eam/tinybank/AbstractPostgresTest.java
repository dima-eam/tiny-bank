package org.eam.tinybank;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for tests that run on PostgreSQL in Docker, because H2 behaves differently and hides bugs, e.g. deadlocks
 * and locks in read-only transactions. Skipped if Docker is not running.
 * <p>
 * The container is started once and shared by all test classes. It is not annotated with {@code @Container}, because
 * then it would be stopped after each test class, while Spring reuses cached contexts that point to it. Testcontainers
 * removes it when tests end.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractPostgresTest {

    /**
     * Uses the same image as docker-compose.yml. Deadlock timeout is lowered from 1s to 100ms, otherwise a failing test
     * takes minutes.
     */
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
        DockerImageName.parse("pgvector/pgvector:pg18").asCompatibleSubstituteFor("postgres"))
        .withCommand("postgres", "-c", "deadlock_timeout=100ms");

    static {
        POSTGRES.start();
    }

}