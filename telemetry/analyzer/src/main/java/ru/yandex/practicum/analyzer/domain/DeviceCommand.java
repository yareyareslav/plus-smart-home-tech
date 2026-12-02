package ru.yandex.practicum.analyzer.domain;

import java.time.Instant;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ActionDefinition;

public record DeviceCommand(String hubId, String scenarioName, ActionDefinition action, Instant timestamp) {
}
