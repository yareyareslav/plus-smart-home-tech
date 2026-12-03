package ru.yandex.practicum.analyzer.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import ru.yandex.practicum.analyzer.model.ScenarioAction;
import ru.yandex.practicum.analyzer.model.ScenarioActionId;
import java.util.Collection;
import java.util.List;

public interface ScenarioActionRepository extends JpaRepository<ScenarioAction, ScenarioActionId> {
    @Query("select link.action.id from ScenarioAction link where link.scenario.id in :ids")
    List<Long> findActionIdsByScenarioIds(Collection<Long> ids);

    @Modifying
    @Query("delete from ScenarioAction link where link.scenario.id in :ids")
    void deleteByScenarioIds(Collection<Long> ids);

    @Query("select link from ScenarioAction link join fetch link.action join fetch link.sensor "
            + "where link.scenario.id in :ids order by link.action.id")
    List<ScenarioAction> findAllByScenarioIds(Collection<Long> ids);

    @Query("select link.scenario.id from ScenarioAction link where link.sensor.id = :sensorId")
    List<Long> findScenarioIdsBySensorId(String sensorId);
}
