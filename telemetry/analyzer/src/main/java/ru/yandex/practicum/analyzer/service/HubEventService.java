package ru.yandex.practicum.analyzer.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.analyzer.model.Action;
import ru.yandex.practicum.analyzer.model.Condition;
import ru.yandex.practicum.analyzer.model.Scenario;
import ru.yandex.practicum.analyzer.model.ScenarioAction;
import ru.yandex.practicum.analyzer.model.ScenarioCondition;
import ru.yandex.practicum.analyzer.model.Sensor;
import ru.yandex.practicum.analyzer.repository.ActionRepository;
import ru.yandex.practicum.analyzer.repository.ConditionRepository;
import ru.yandex.practicum.analyzer.repository.ScenarioActionRepository;
import ru.yandex.practicum.analyzer.repository.ScenarioConditionRepository;
import ru.yandex.practicum.analyzer.repository.ScenarioRepository;
import ru.yandex.practicum.analyzer.repository.SensorRepository;
import ru.yandex.practicum.kafka.telemetry.event.ActionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceActionAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceAddedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceRemovedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.HubEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioAddedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioConditionAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioRemovedEventAvro;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class HubEventService {
    private final SensorRepository sensors;
    private final ScenarioRepository scenarios;
    private final ConditionRepository conditions;
    private final ActionRepository actions;
    private final ScenarioConditionRepository scenarioConditions;
    private final ScenarioActionRepository scenarioActions;

    public HubEventService(SensorRepository sensors, ScenarioRepository scenarios, ConditionRepository conditions,
                           ActionRepository actions, ScenarioConditionRepository scenarioConditions,
                           ScenarioActionRepository scenarioActions) {
        this.sensors = sensors;
        this.scenarios = scenarios;
        this.conditions = conditions;
        this.actions = actions;
        this.scenarioConditions = scenarioConditions;
        this.scenarioActions = scenarioActions;
    }

    @Transactional
    public void handle(HubEventAvro event) {
        String hubId = required(event.getHubId());
        switch (event.getPayload()) {
            case DeviceAddedEventAvro added -> addDevice(hubId, added);
            case DeviceRemovedEventAvro removed -> removeDevice(hubId, required(removed.getId()));
            case ScenarioAddedEventAvro added -> saveScenario(hubId, added);
            case ScenarioRemovedEventAvro removed -> scenarios.findByHubIdAndName(hubId, required(removed.getName()))
                    .ifPresent(this::deleteScenario);
            case null, default -> throw new IllegalArgumentException("Unsupported hub event payload");
        }
    }

    private void addDevice(String hubId, DeviceAddedEventAvro event) {
        String id = required(event.getId());
        var existing = sensors.findById(id);
        if (existing.isPresent()) {
            if (!existing.get().getHubId().equals(hubId)) {
                throw new IllegalArgumentException("Device already belongs to another hub: " + id);
            }
            return;
        }
        sensors.save(new Sensor(id, hubId));
    }

    private void removeDevice(String hubId, String sensorId) {
        sensors.findByIdAndHubId(sensorId, hubId).ifPresent(sensor -> {
            var ids = Stream.concat(scenarioConditions.findScenarioIdsBySensorId(sensorId).stream(),
                    scenarioActions.findScenarioIdsBySensorId(sensorId).stream()).distinct().toList();
            if (!ids.isEmpty()) {
                deleteDetails(ids);
                scenarios.deleteAllByIdInBatch(ids);
            }
            sensors.delete(sensor);
        });
    }

    private void saveScenario(String hubId, ScenarioAddedEventAvro event) {
        String name = required(event.getName());
        var ids = Stream.concat(event.getConditions().stream().map(ScenarioConditionAvro::getSensorId),
                event.getActions().stream().map(DeviceActionAvro::getSensorId))
                .map(HubEventService::required).collect(Collectors.toSet());
        Map<String, Sensor> devices = sensors.findByIdInAndHubId(ids, hubId).stream()
                .collect(Collectors.toMap(Sensor::getId, Function.identity()));
        if (!devices.keySet().equals(ids)) {
            throw new IllegalArgumentException("Every scenario device must exist in hub " + hubId);
        }
        event.getConditions().forEach(condition -> {
            if (condition.getType() == null || condition.getOperation() == null) {
                throw new IllegalArgumentException("Condition type and operation are required");
            }
            conditionValue(condition);
        });
        event.getActions().forEach(action -> {
            if (action.getType() == null || (action.getType() == ActionTypeAvro.SET_VALUE && action.getValue() == null)) {
                throw new IllegalArgumentException("Action type and SET_VALUE value are required");
            }
        });

        Scenario scenario = scenarios.findByHubIdAndName(hubId, name).orElseGet(() ->
                scenarios.save(new Scenario(hubId, name)));
        deleteDetails(List.of(scenario.getId()));
        List<Condition> newConditions = conditions.saveAll(event.getConditions().stream()
                .map(source -> new Condition(source.getType(), source.getOperation(), conditionValue(source)))
                .toList());
        List<Action> newActions = actions.saveAll(event.getActions().stream()
                .map(source -> new Action(source.getType(), source.getValue())).toList());
        List<ScenarioCondition> conditionLinks = new ArrayList<>();
        for (int i = 0; i < newConditions.size(); i++) {
            conditionLinks.add(new ScenarioCondition(scenario,
                    devices.get(event.getConditions().get(i).getSensorId()), newConditions.get(i)));
        }
        List<ScenarioAction> actionLinks = new ArrayList<>();
        for (int i = 0; i < newActions.size(); i++) {
            actionLinks.add(new ScenarioAction(scenario,
                    devices.get(event.getActions().get(i).getSensorId()), newActions.get(i)));
        }
        scenarioConditions.saveAll(conditionLinks);
        scenarioActions.saveAll(actionLinks);
    }

    private static int conditionValue(ScenarioConditionAvro condition) {
        Object value = condition.getValue();
        boolean booleanType = condition.getType() == ConditionTypeAvro.MOTION
                || condition.getType() == ConditionTypeAvro.SWITCH;
        if (booleanType) {
            if (value instanceof Boolean flag) return flag ? 1 : 0;
            if (value instanceof Integer number && (number == 0 || number == 1)) return number;
        } else if (value instanceof Integer number) {
            return number;
        }
        throw new IllegalArgumentException("Invalid value for condition " + condition.getType());
    }

    private void deleteScenario(Scenario scenario) {
        List<Long> ids = List.of(scenario.getId());
        deleteDetails(ids);
        scenarios.deleteAllByIdInBatch(ids);
    }

    private void deleteDetails(List<Long> scenarioIds) {
        var conditionIds = scenarioConditions.findConditionIdsByScenarioIds(scenarioIds);
        var actionIds = scenarioActions.findActionIdsByScenarioIds(scenarioIds);
        scenarioConditions.deleteByScenarioIds(scenarioIds);
        scenarioActions.deleteByScenarioIds(scenarioIds);
        if (!conditionIds.isEmpty()) {
            conditions.deleteAllByIdInBatch(conditionIds);
        }
        if (!actionIds.isEmpty()) {
            actions.deleteAllByIdInBatch(actionIds);
        }
    }

    private static String required(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Identifier must not be blank");
        }
        return value;
    }
}
