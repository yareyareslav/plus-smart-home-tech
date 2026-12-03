package ru.yandex.practicum.analyzer.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.yandex.practicum.analyzer.model.Scenario;

public interface ScenarioRepository extends JpaRepository<Scenario, Long> {
    java.util.List<Scenario> findByHubIdOrderByIdAsc(String hubId);
    java.util.Optional<Scenario> findByHubIdAndName(String hubId, String name);
}
