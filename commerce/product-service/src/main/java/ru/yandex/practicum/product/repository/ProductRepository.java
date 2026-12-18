package ru.yandex.practicum.product.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.yandex.practicum.product.entity.Product;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Override
    @Query("select p from Product p left join fetch p.category where p.id = :id")
    Optional<Product> findById(@Param("id") Long id);

    @Query("select p from Product p left join fetch p.category where p.active = true")
    List<Product> findByActiveTrue();

    @Query("select p from Product p left join fetch p.category where p.category.id = :categoryId and p.active = true")
    List<Product> findByCategoryIdAndActiveTrue(@Param("categoryId") Long categoryId);

    @Query("""
            select p from Product p left join fetch p.category
            where p.active = true
              and upper(p.name) like upper(concat('%', :#{escape(#query)}, '%')) escape :#{escapeCharacter()}
            """)
    List<Product> findByActiveTrueAndNameContainingIgnoreCase(@Param("query") String query);
}
