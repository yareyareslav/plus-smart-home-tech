package ru.yandex.practicum.product;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.yandex.practicum.product.dto.ProductDto;
import ru.yandex.practicum.product.entity.Category;
import ru.yandex.practicum.product.entity.Product;
import ru.yandex.practicum.product.repository.CategoryRepository;
import ru.yandex.practicum.product.repository.ProductRepository;
import ru.yandex.practicum.product.service.CatalogService;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:catalog_query_test;DB_CLOSE_DELAY=-1",
        "spring.jpa.open-in-view=false",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
class CatalogQueryTest {
    @Autowired private CatalogService catalog;
    @Autowired private ProductRepository products;
    @Autowired private CategoryRepository categories;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Statistics statistics;
    private Long categoryId;
    private Long productId;

    @BeforeEach
    void setUp() {
        products.deleteAll();
        categories.deleteAll();
        Category lighting = createCategory("Lighting");
        Category sensors = createCategory("Sensors");
        categoryId = lighting.getId();
        productId = createProduct("Smart lamp", lighting, true).getId();
        createProduct("Smart sensor", sensors, true);
        createProduct("Smart standalone", null, true);
        createProduct("Smart inactive", lighting, false);
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
    }

    @Test
    void listsActiveProductsAndCategoriesInOneQuery() {
        assertCatalog(catalog.products());
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void searchesProductsAndCategoriesInOneQuery() {
        assertCatalog(catalog.search("SMART"));
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_", "\\"})
    void searchesSpecialCharactersLiterally(String query) {
        Long id = createProduct("Literal " + query, null, true).getId();
        statistics.clear();

        assertThat(catalog.search(query)).extracting(ProductDto::id).containsExactly(id);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void loadsProductAndCategoryInOneQuery() {
        ProductDto product = catalog.product(productId);

        assertThat(product.category().name()).isEqualTo("Lighting");
        assertThat(product.category().description()).isEqualTo("Lighting description");
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void filtersByCategoryWithOnlyValidationAndProductsQueries() {
        assertThat(catalog.byCategory(categoryId)).singleElement().satisfies(product -> {
            assertThat(product.id()).isEqualTo(productId);
            assertThat(product.category().id()).isEqualTo(categoryId);
        });
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    private void assertCatalog(List<ProductDto> result) {
        assertThat(result).extracting(ProductDto::name,
                        product -> product.category() == null ? null : product.category().name())
                .containsExactlyInAnyOrder(tuple("Smart lamp", "Lighting"),
                        tuple("Smart sensor", "Sensors"), tuple("Smart standalone", null));
    }

    private Category createCategory(String name) {
        Category category = new Category();
        category.setName(name);
        category.setDescription(name + " description");
        return categories.saveAndFlush(category);
    }

    private Product createProduct(String name, Category category, boolean active) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(new BigDecimal("12.34"));
        product.setCategory(category);
        product.setActive(active);
        return products.saveAndFlush(product);
    }
}
