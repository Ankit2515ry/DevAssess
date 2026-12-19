package dev.devassess.platform.test;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for tests that need a real PostgreSQL. Testcontainers starts it in Docker on a free
 * port, separate from the development database.
 *
 * <p>The container is static and started once, so all test classes of a module share it.
 * Testcontainers removes it when the test run ends. {@code @ServiceConnection} gives its address
 * and password to Spring, so the tests need no database settings.
 */
public abstract class PostgresIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");

    static {
        POSTGRES.start();
    }
}
