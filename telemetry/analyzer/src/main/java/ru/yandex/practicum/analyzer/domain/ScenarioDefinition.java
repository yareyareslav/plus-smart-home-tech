package ru.yandex.practicum.analyzer.domain;

import ru.yandex.practicum.kafka.telemetry.event.ActionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionOperationAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionTypeAvro;

import java.util.List;

public record ScenarioDefinition(String name, List<ConditionDefinition> conditions, List<ActionDefinition> actions) {
    public ScenarioDefinition {
        conditions = List.copyOf(conditions);
        actions = List.copyOf(actions);
    }

    public record ConditionDefinition(String sensorId, ConditionTypeAvro type,
                                      ConditionOperationAvro operation, int value) {
    }

    public record ActionDefinition(String sensorId, ActionTypeAvro type, Integer value) {
    }
}
