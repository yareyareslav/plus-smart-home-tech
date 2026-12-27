package ru.yandex.practicum.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.order.client.InventoryClient;
import ru.yandex.practicum.order.client.ProductClient;
import ru.yandex.practicum.order.dto.*;
import ru.yandex.practicum.order.entity.Order;
import ru.yandex.practicum.order.entity.OrderItem;
import ru.yandex.practicum.order.exception.NotFoundException;
import ru.yandex.practicum.order.exception.OrderConflictException;
import ru.yandex.practicum.order.mapper.OrderMapper;
import ru.yandex.practicum.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {
    private final OrderRepository repository;
    private final ProductClient products;
    private final InventoryClient inventory;

    @Transactional
    public OrderDto create(CreateOrderRequest request) {
        Order order = new Order();
        order.setCustomerName(request.customerName());
        order.setCustomerEmail(request.customerEmail());
        BigDecimal total = BigDecimal.ZERO;
        Map<Long, ProductClient.Product> catalog = new HashMap<>();
        Map<Long, Long> quantities = new HashMap<>();
        for (OrderItemRequest entry : request.items()) {
            quantities.merge(entry.productId(), entry.quantity().longValue(), Long::sum);
        }
        for (Map.Entry<Long, Long> entry : quantities.entrySet()) {
            ProductClient.Product product = products.get(entry.getKey());
            if (!Boolean.TRUE.equals(product.active())) {
                throw new OrderConflictException("Товар недоступен для заказа: " + entry.getKey());
            }
            InventoryClient.Stock stock = inventory.get(entry.getKey());
            if (stock.availableQuantity() < entry.getValue()) {
                throw new OrderConflictException("Недостаточно товара: " + entry.getKey());
            }
            catalog.put(entry.getKey(), product);
        }
        for (OrderItemRequest entry : request.items()) {
            ProductClient.Product product = catalog.get(entry.productId());
            OrderItem item = new OrderItem();
            item.setProductId(entry.productId());
            item.setProductName(product.name());
            item.setQuantity(entry.quantity());
            item.setPrice(product.price());
            order.addItem(item);
            total = total.add(product.price().multiply(BigDecimal.valueOf(entry.quantity())));
        }
        order.setTotalPrice(total);
        return OrderMapper.toDto(repository.saveAndFlush(order));
    }

    public OrderDto get(Long id) {
        return OrderMapper.toDto(repository.findById(id).orElseThrow(() -> new NotFoundException("Заказ не найден: " + id)));
    }

    public List<OrderDto> all() {
        return repository.findAll().stream().map(OrderMapper::toDto).toList();
    }

    public List<OrderDto> byEmail(String email) {
        return repository.findByCustomerEmail(email).stream().map(OrderMapper::toDto).toList();
    }
}
