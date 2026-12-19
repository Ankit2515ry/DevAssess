package dev.devassess.platform.test;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Base class for tests of a whole service: a real PostgreSQL, and tokens from TestIdentityProvider. */
public abstract class ServiceIntegrationTest extends PostgresIntegrationTest {

    @DynamicPropertySource
    static void identityProvider(DynamicPropertyRegistry registry) {
        TestIdentityProvider.register(registry);
    }
}
