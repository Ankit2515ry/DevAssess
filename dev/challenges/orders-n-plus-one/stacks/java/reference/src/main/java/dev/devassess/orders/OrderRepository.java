package dev.devassess.orders;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    /** Loads customers and items together with the orders, in one statement. */
    @EntityGraph(attributePaths = {"customer", "items"})
    List<CustomerOrder> findAllByOrderByIdDesc();
}
