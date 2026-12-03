package ru.yandex.practicum.analyzer.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import ru.yandex.practicum.analyzer.model.ScenarioCondition;
import ru.yandex.practicum.analyzer.model.ScenarioConditionId;
import java.util.Collection;
import java.util.List;

public interface ScenarioConditionRepository extends JpaRepository<ScenarioCondition, ScenarioConditionId> {
    @Query("select link.condition.id from ScenarioCondition link where link.scenario.id in :ids")
    List<Long> findConditionIdsByScenarioIds(Collection<Long> ids);

    @Modifying
    @Query("delete from ScenarioCondition link where link.scenario.id in :ids")
    void deleteByScenarioIds(Collection<Long> ids);

    @Query("select link from ScenarioCondition link join fetch link.condition join fetch link.sensor "
            + "where link.scenario.id in :ids order by link.condition.id")
    List<ScenarioCondition> findAllByScenarioIds(Collection<Long> ids);

    @Query("select link.scenario.id from ScenarioCondition link where link.sensor.id = :sensorId")
    List<Long> findScenarioIdsBySensorId(String sensorId);
}
