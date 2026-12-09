package ru.yandex.practicum.analyzer.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.yandex.practicum.analyzer.model.Sensor;

public interface SensorRepository extends JpaRepository<Sensor, String> {
    java.util.Optional<Sensor> findByIdAndHubId(String id, String hubId);
    java.util.List<Sensor> findByIdInAndHubId(java.util.Collection<String> ids, String hubId);
}
