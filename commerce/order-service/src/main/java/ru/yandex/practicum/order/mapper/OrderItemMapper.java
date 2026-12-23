package ru.yandex.practicum.order.mapper;

import ru.yandex.practicum.order.dto.OrderItemDto;
import ru.yandex.practicum.order.entity.OrderItem;

public final class OrderItemMapper {
    private OrderItemMapper() {
    }

    public static OrderItemDto toDto(OrderItem item) {
        return new OrderItemDto(item.getId(), item.getProductId(), item.getProductName(),
                item.getQuantity(), item.getPrice());
    }
}
