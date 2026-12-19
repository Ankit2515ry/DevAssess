package dev.devassess.platform.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
class PostgresIntegrationTestIT extends PostgresIntegrationTest {

    @SpringBootApplication
    static class TestApplication {
    }

    @Autowired
    private JdbcClient jdbc;

    @Test
    void connectsToPostgresThatCreatesTimeOrderedIds() {
        UUID id = jdbc.sql("SELECT uuidv7()").query(UUID.class).single();   // new in PostgreSQL 18

        assertThat(id.version()).isEqualTo(7);
    }
}
