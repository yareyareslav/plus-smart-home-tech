package ru.yandex.practicum.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.yandex.practicum.order.entity.Order;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    @Override
    @Query("select o from Order o left join fetch o.items where o.id = :id")
    Optional<Order> findById(@Param("id") Long id);

    @Override
    @Query("select o from Order o left join fetch o.items")
    List<Order> findAll();

    @Query("select o from Order o left join fetch o.items where o.customerEmail = :email")
    List<Order> findByCustomerEmail(@Param("email") String email);
}
