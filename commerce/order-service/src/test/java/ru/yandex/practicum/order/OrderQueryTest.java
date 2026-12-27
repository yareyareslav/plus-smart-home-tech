package ru.yandex.practicum.order;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.yandex.practicum.order.dto.CreateOrderRequest;
import ru.yandex.practicum.order.dto.OrderDto;
import ru.yandex.practicum.order.dto.OrderItemDto;
import ru.yandex.practicum.order.dto.OrderItemRequest;
import ru.yandex.practicum.order.repository.OrderRepository;
import ru.yandex.practicum.order.service.OrderService;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:order_query_test;DB_CLOSE_DELAY=-1",
        "spring.jpa.open-in-view=false",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
class OrderQueryTest extends OrderServiceTestSupport {
    @Autowired private OrderService orders;
    @Autowired private OrderRepository repository;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;
    private Long orderId;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        orderId = createOrder("buyer@example.com").id();
        createOrder("buyer@example.com");
        createOrder("other@example.com");
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
    }

    @Test
    void listsOrdersAndItemsInOneQueryWithoutDuplicateOrders() {
        List<OrderDto> result = orders.all();

        assertThat(result).hasSize(3);
        assertThat(result).extracting(OrderDto::id).doesNotHaveDuplicates();
        assertThat(result).allSatisfy(this::assertItems);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void filtersOrdersByEmailAndLoadsItemsInOneQuery() {
        List<OrderDto> result = orders.byEmail("buyer@example.com");

        assertThat(result).hasSize(2);
        assertThat(result).extracting(OrderDto::id).doesNotHaveDuplicates();
        assertThat(result).allSatisfy(order -> {
            assertThat(order.customerEmail()).isEqualTo("buyer@example.com");
            assertItems(order);
        });
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void loadsOrderAndItemsInOneQuery() {
        OrderDto order = orders.get(orderId);

        assertThat(order.id()).isEqualTo(orderId);
        assertItems(order);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    private OrderDto createOrder(String email) {
        return orders.create(new CreateOrderRequest("Buyer", email, List.of(
                new OrderItemRequest(1L, "Lamp", 2, new BigDecimal("12.34")),
                new OrderItemRequest(2L, "Sensor", 1, new BigDecimal("5.00")))));
    }

    private void assertItems(OrderDto order) {
        assertThat(order.items()).extracting(OrderItemDto::productName).containsExactly("Lamp", "Sensor");
        assertThat(order.items()).extracting(OrderItemDto::id).isSorted();
        assertThat(order.totalPrice()).isEqualByComparingTo("29.68");
    }
}
