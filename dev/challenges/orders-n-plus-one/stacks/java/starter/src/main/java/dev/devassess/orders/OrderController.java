package dev.devassess.orders;

import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

    public record OrderView(long id, String customer, int pieces, List<String> products) {
    }

    private final OrderRepository orders;

    public OrderController(OrderRepository orders) {
        this.orders = orders;
    }

    /** The newest order first. */
    @GetMapping("/orders")
    @Transactional(readOnly = true)
    public List<OrderView> list() {
        return orders.findAllByOrderByIdDesc().stream()
                .map(order -> new OrderView(order.getId(), order.getCustomer().getName(),
                        order.getItems().stream().mapToInt(OrderItem::getQuantity).sum(),
                        order.getItems().stream().map(OrderItem::getProduct).sorted().toList()))
                .toList();
    }
}
