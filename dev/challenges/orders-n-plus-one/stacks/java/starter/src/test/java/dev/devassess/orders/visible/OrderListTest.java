package dev.devassess.orders.visible;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.orders.Customer;
import dev.devassess.orders.CustomerOrder;
import dev.devassess.orders.OrderItem;
import dev.devassess.orders.OrderRepository;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureRestTestClient
class OrderListTest {

    @Autowired
    private RestTestClient client;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private EntityManagerFactory database;

    @BeforeEach
    void startEmpty() {
        orders.deleteAll();
    }

    @Test
    void listsOrdersWithTheirProducts() {
        save(2);
        client.get().uri("/orders").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(2)
                .jsonPath("$[0].customer").isEqualTo("Customer 1")
                .jsonPath("$[0].pieces").isEqualTo(3)
                .jsonPath("$[0].products[0]").isEqualTo("Apple");
    }

    @Test
    void twentyOrdersNeedAFewStatements() {
        save(20);
        assertThat(statements()).isLessThanOrEqualTo(3);
    }

    private void save(int count) {
        orders.saveAll(IntStream.range(0, count).mapToObj(i -> new CustomerOrder(new Customer("Customer " + i),
                List.of(new OrderItem("Apple", 2), new OrderItem("Bread", 1)))).toList());
    }

    /** How many SQL statements one request needs. */
    private long statements() {
        var statistics = database.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        client.get().uri("/orders").exchange().expectStatus().isOk();
        return statistics.getPrepareStatementCount();
    }
}
