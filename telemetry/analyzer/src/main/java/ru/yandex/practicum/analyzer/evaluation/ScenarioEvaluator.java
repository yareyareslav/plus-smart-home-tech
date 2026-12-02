package ru.yandex.practicum.analyzer.evaluation;

import org.springframework.stereotype.Component;
import ru.yandex.practicum.analyzer.domain.DeviceCommand;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ConditionDefinition;
import ru.yandex.practicum.kafka.telemetry.event.SensorsSnapshotAvro;

import java.util.List;

@Component
public class ScenarioEvaluator {
    private final SensorValueExtractor extractor;

    public ScenarioEvaluator(SensorValueExtractor extractor) {
        this.extractor = extractor;
    }

    public List<DeviceCommand> evaluate(SensorsSnapshotAvro snapshot, List<ScenarioDefinition> scenarios) {
        return scenarios.stream()
                .filter(scenario -> !scenario.conditions().isEmpty())
                .filter(scenario -> scenario.conditions().stream().allMatch(condition -> matches(snapshot, condition)))
                .flatMap(scenario -> scenario.actions().stream().map(action ->
                        new DeviceCommand(snapshot.getHubId(), scenario.name(), action, snapshot.getTimestamp())))
                .toList();
    }

    private boolean matches(SensorsSnapshotAvro snapshot, ConditionDefinition condition) {
        var state = snapshot.getSensorsState().get(condition.sensorId());
        if (state == null) {
            return false;
        }
        var value = extractor.extract(condition.type(), state.getData());
        if (value.isEmpty()) {
            return false;
        }
        return switch (condition.operation()) {
            case EQUALS -> value.getAsInt() == condition.value();
            case GREATER_THAN -> value.getAsInt() > condition.value();
            case LOWER_THAN -> value.getAsInt() < condition.value();
        };
    }
}
