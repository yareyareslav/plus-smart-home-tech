package ru.yandex.practicum.inventory.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.inventory.dto.*;
import ru.yandex.practicum.inventory.entity.Inventory;
import ru.yandex.practicum.inventory.exception.InsufficientStockException;
import ru.yandex.practicum.inventory.exception.NotFoundException;
import ru.yandex.practicum.inventory.repository.InventoryRepository;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryService {
    private final InventoryRepository repository;

    public List<InventoryDto> all() {
        return repository.findAll().stream().map(this::toDto).toList();
    }

    public InventoryDto get(Long productId) {
        return toDto(requireInventory(productId));
    }

    @Transactional
    public InventoryDto create(UpdateInventoryRequest request) {
        if (repository.existsByProductId(request.productId())) {
            throw new IllegalArgumentException("Складская запись уже существует: " + request.productId());
        }
        Inventory inventory = new Inventory();
        inventory.setProductId(request.productId());
        inventory.setQuantity(request.quantity());
        return toDto(repository.saveAndFlush(inventory));
    }

    @Transactional
    public InventoryDto update(UpdateInventoryRequest request) {
        Inventory inventory = requireInventory(request.productId());
        if (request.quantity() < inventory.getReservedQuantity()) {
            throw new InsufficientStockException("Общее количество не может быть меньше зарезервированного");
        }
        inventory.setQuantity(request.quantity());
        repository.flush();
        return toDto(inventory);
    }

    @Transactional
    public ReserveResponse reserve(ReserveRequest request) {
        Inventory inventory = requireInventory(request.productId());
        if (request.quantity() > inventory.getAvailableQuantity()) {
            throw new InsufficientStockException("Недостаточно товара: " + request.productId());
        }
        inventory.setReservedQuantity(inventory.getReservedQuantity() + request.quantity());
        repository.flush();
        return new ReserveResponse(true, inventory.getAvailableQuantity(), "Товар зарезервирован");
    }

    private Inventory requireInventory(Long productId) {
        return repository.findByProductId(productId)
                .orElseThrow(() -> new NotFoundException("Складская запись не найдена: " + productId));
    }

    private InventoryDto toDto(Inventory inventory) {
        return new InventoryDto(inventory.getId(), inventory.getProductId(), inventory.getQuantity(),
                inventory.getReservedQuantity(), inventory.getAvailableQuantity());
    }
}
