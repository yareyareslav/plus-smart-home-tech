package ru.yandex.practicum.order.config;

import feign.codec.ErrorDecoder;
import org.springframework.cloud.openfeign.CircuitBreakerNameResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.yandex.practicum.order.exception.NotFoundException;
import ru.yandex.practicum.order.exception.OrderConflictException;

@Configuration(proxyBeanMethods = false)
public class FeignConfiguration {
    @Bean
    CircuitBreakerNameResolver circuitBreakerNameResolver() {
        return (clientName, target, method) -> clientName;
    }

    @Bean
    ErrorDecoder errorDecoder() {
        ErrorDecoder delegate = new ErrorDecoder.Default();
        return (methodKey, response) -> switch (response.status()) {
            case 400 -> new IllegalArgumentException("Некорректный запрос к зависимому сервису");
            case 404 -> new NotFoundException("Товар или складская запись не найдены");
            case 409 -> new OrderConflictException("Недостаточно доступного товара");
            default -> delegate.decode(methodKey, response);
        };
    }
}
