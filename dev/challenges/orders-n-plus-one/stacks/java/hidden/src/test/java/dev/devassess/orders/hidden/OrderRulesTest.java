package dev.devassess.orders.hidden;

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
class OrderRulesTest {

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
    void moreOrdersNeedTheSameStatements() {
        save(5);
        long few = statements();
        save(95);
        assertThat(statements()).isEqualTo(few);
    }

    @Test
    void ordersWithoutItemsStayInTheList() {
        orders.save(new CustomerOrder(new Customer("Asha"), List.of()));
        client.get().uri("/orders").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(1).jsonPath("$[0].pieces").isEqualTo(0);
        save(30);
        assertThat(statements()).isLessThanOrEqualTo(3);
    }

    @Test
    void everyOrderAppearsOnceAndTheNewestFirst() {
        save(10);
        client.get().uri("/orders").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(10)
                .jsonPath("$[0].customer").isEqualTo("Customer 9")
                .jsonPath("$[9].customer").isEqualTo("Customer 0");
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
