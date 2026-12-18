package ru.yandex.practicum.product.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.product.dto.*;
import ru.yandex.practicum.product.entity.Category;
import ru.yandex.practicum.product.entity.Product;
import ru.yandex.practicum.product.exception.NotFoundException;
import ru.yandex.practicum.product.repository.CategoryRepository;
import ru.yandex.practicum.product.repository.ProductRepository;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogService {
    private final CategoryRepository categories;
    private final ProductRepository products;

    public List<CategoryDto> categories() {
        return categories.findAll().stream().map(this::toDto).toList();
    }

    public CategoryDto category(Long id) {
        return toDto(requireCategory(id));
    }

    @Transactional
    public CategoryDto createCategory(CreateCategoryRequest request) {
        Category category = new Category();
        category.setName(request.name());
        category.setDescription(request.description());
        return toDto(categories.save(category));
    }

    public List<ProductDto> products() {
        return products.findByActiveTrue().stream().map(this::toDto).toList();
    }

    public ProductDto product(Long id) {
        return toDto(requireProduct(id));
    }

    public List<ProductDto> byCategory(Long categoryId) {
        requireCategory(categoryId);
        return products.findByCategoryIdAndActiveTrue(categoryId).stream().map(this::toDto).toList();
    }

    public List<ProductDto> search(String query) {
        return products.findByActiveTrueAndNameContainingIgnoreCase(query).stream().map(this::toDto).toList();
    }

    @Transactional
    public ProductDto createProduct(CreateProductRequest request) {
        Product product = new Product();
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setImageUrl(request.imageUrl());
        if (request.categoryId() != null) {
            product.setCategory(requireCategory(request.categoryId()));
        }
        return toDto(products.save(product));
    }

    @Transactional
    public ProductDto updateProduct(Long id, UpdateProductRequest request) {
        Product product = requireProduct(id);
        if (request.name() != null) {
            if (request.name().isBlank()) {
                throw new IllegalArgumentException("Название товара обязательно");
            }
            product.setName(request.name());
        }
        if (request.description() != null) {
            product.setDescription(request.description());
        }
        if (request.price() != null) {
            product.setPrice(request.price());
        }
        if (request.categoryId() != null) {
            product.setCategory(requireCategory(request.categoryId()));
        }
        if (request.imageUrl() != null) {
            product.setImageUrl(request.imageUrl());
        }
        if (request.active() != null) {
            product.setActive(request.active());
        }
        return toDto(product);
    }

    private Category requireCategory(Long id) {
        return categories.findById(id).orElseThrow(() -> new NotFoundException("Категория не найдена: " + id));
    }

    private Product requireProduct(Long id) {
        return products.findById(id).orElseThrow(() -> new NotFoundException("Товар не найден: " + id));
    }

    private CategoryDto toDto(Category category) {
        return new CategoryDto(category.getId(), category.getName(), category.getDescription());
    }

    private ProductDto toDto(Product product) {
        return new ProductDto(product.getId(), product.getName(), product.getDescription(), product.getPrice(),
                product.getCategory() == null ? null : toDto(product.getCategory()),
                product.getImageUrl(), product.isActive());
    }
}
