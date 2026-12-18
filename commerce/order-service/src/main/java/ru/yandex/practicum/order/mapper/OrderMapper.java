package ru.yandex.practicum.order.mapper;

import ru.yandex.practicum.order.dto.OrderDto;
import ru.yandex.practicum.order.entity.Order;

public final class OrderMapper {
    private OrderMapper() {
    }

    public static OrderDto toDto(Order order) {
        return new OrderDto(order.getId(), order.getCustomerName(), order.getCustomerEmail(), order.getStatus(),
                order.getTotalPrice(), order.getStatusDetails(), order.getCreatedAt(),
                order.getItems().stream().map(OrderItemMapper::toDto).toList());
    }
}
