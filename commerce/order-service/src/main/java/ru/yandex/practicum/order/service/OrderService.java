package ru.yandex.practicum.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.order.dto.*;
import ru.yandex.practicum.order.entity.Order;
import ru.yandex.practicum.order.entity.OrderItem;
import ru.yandex.practicum.order.exception.NotFoundException;
import ru.yandex.practicum.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {
    private final OrderRepository repository;

    @Transactional
    public OrderDto create(CreateOrderRequest request) {
        Order order = new Order();
        order.setCustomerName(request.customerName());
        order.setCustomerEmail(request.customerEmail());
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest entry : request.items()) {
            OrderItem item = new OrderItem();
            item.setProductId(entry.productId());
            item.setProductName(entry.productName());
            item.setQuantity(entry.quantity());
            item.setPrice(entry.price());
            order.addItem(item);
            total = total.add(entry.price().multiply(BigDecimal.valueOf(entry.quantity())));
        }
        order.setTotalPrice(total);
        return toDto(repository.saveAndFlush(order));
    }

    public OrderDto get(Long id) {
        return toDto(repository.findById(id).orElseThrow(() -> new NotFoundException("Заказ не найден: " + id)));
    }

    public List<OrderDto> all() {
        return repository.findAll().stream().map(this::toDto).toList();
    }

    public List<OrderDto> byEmail(String email) {
        return repository.findByCustomerEmail(email).stream().map(this::toDto).toList();
    }

    private OrderDto toDto(Order order) {
        return new OrderDto(order.getId(), order.getCustomerName(), order.getCustomerEmail(), order.getStatus(),
                order.getTotalPrice(), order.getStatusDetails(), order.getCreatedAt(),
                order.getItems().stream().map(item -> new OrderItemDto(item.getId(), item.getProductId(),
                        item.getProductName(), item.getQuantity(), item.getPrice())).toList());
    }
}
