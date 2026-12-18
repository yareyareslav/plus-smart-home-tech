package ru.yandex.practicum.product.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import ru.yandex.practicum.product.dto.*;
import ru.yandex.practicum.product.service.CatalogService;
import java.util.List;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {
    private final CatalogService catalog;

    @GetMapping
    public List<ProductDto> all() {
        return catalog.products();
    }

    @GetMapping("/{id}")
    public ProductDto get(@PathVariable Long id) {
        return catalog.product(id);
    }

    @GetMapping("/category/{categoryId}")
    public List<ProductDto> byCategory(@PathVariable Long categoryId) {
        return catalog.byCategory(categoryId);
    }

    @GetMapping("/search")
    public List<ProductDto> search(@RequestParam String query) {
        return catalog.search(query);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductDto create(@Valid @RequestBody CreateProductRequest request) {
        return catalog.createProduct(request);
    }

    @PatchMapping("/{id}")
    public ProductDto update(@PathVariable Long id, @Valid @RequestBody UpdateProductRequest request) {
        return catalog.updateProduct(id, request);
    }
}
