package ru.yandex.practicum.analyzer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ActionDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ConditionDefinition;
import ru.yandex.practicum.analyzer.evaluation.ScenarioEvaluator;
import ru.yandex.practicum.analyzer.evaluation.SensorValueExtractor;
import ru.yandex.practicum.kafka.telemetry.event.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ScenarioEvaluatorTest {
    private final ScenarioEvaluator evaluator = new ScenarioEvaluator(new SensorValueExtractor());
    private static final Instant TIME = Instant.parse("2026-01-01T00:00:00Z");

    static Stream<Object[]> readings() {
        return Stream.of(
                new Object[]{ConditionTypeAvro.MOTION, new MotionSensorAvro(1, true, 1), 1},
                new Object[]{ConditionTypeAvro.MOTION, new MotionSensorAvro(1, false, 1), 0},
                new Object[]{ConditionTypeAvro.SWITCH, new SwitchSensorAvro(true), 1},
                new Object[]{ConditionTypeAvro.SWITCH, new SwitchSensorAvro(false), 0},
                new Object[]{ConditionTypeAvro.LUMINOSITY, new LightSensorAvro(1, 45), 45},
                new Object[]{ConditionTypeAvro.TEMPERATURE, new TemperatureSensorAvro(20, 68), 20},
                new Object[]{ConditionTypeAvro.TEMPERATURE, new ClimateSensorAvro(21, 50, 600), 21},
                new Object[]{ConditionTypeAvro.HUMIDITY, new ClimateSensorAvro(21, 50, 600), 50},
                new Object[]{ConditionTypeAvro.CO2LEVEL, new ClimateSensorAvro(21, 50, 600), 600});
    }

    @ParameterizedTest
    @MethodSource("readings")
    void extractsEverySupportedReading(ConditionTypeAvro type, Object data, int value) {
        var snapshot = new SensorsSnapshotAvro("hub", TIME, Map.of("sensor", new SensorStateAvro(TIME, data)));
        var result = evaluator.evaluate(snapshot, List.of(scenario(type, ConditionOperationAvro.EQUALS, value)));
        assertThat(result).singleElement().satisfies(command -> {
            assertThat(command.hubId()).isEqualTo("hub");
            assertThat(command.scenarioName()).isEqualTo("scenario");
            assertThat(command.timestamp()).isEqualTo(TIME);
            assertThat(command.action().sensorId()).isEqualTo("heater");
        });
    }

    static Stream<Object[]> comparisons() {
        return Stream.of(
                new Object[]{ConditionOperationAvro.EQUALS, 19, false},
                new Object[]{ConditionOperationAvro.EQUALS, 20, true},
                new Object[]{ConditionOperationAvro.EQUALS, 21, false},
                new Object[]{ConditionOperationAvro.GREATER_THAN, 19, true},
                new Object[]{ConditionOperationAvro.GREATER_THAN, 20, false},
                new Object[]{ConditionOperationAvro.GREATER_THAN, 21, false},
                new Object[]{ConditionOperationAvro.LOWER_THAN, 19, false},
                new Object[]{ConditionOperationAvro.LOWER_THAN, 20, false},
                new Object[]{ConditionOperationAvro.LOWER_THAN, 21, true});
    }

    @ParameterizedTest
    @MethodSource("comparisons")
    void comparesBoundaries(ConditionOperationAvro operation, int threshold, boolean matches) {
        var snapshot = new SensorsSnapshotAvro("hub", TIME,
                Map.of("sensor", new SensorStateAvro(TIME, new TemperatureSensorAvro(20, 68))));
        assertThat(evaluator.evaluate(snapshot, List.of(scenario(ConditionTypeAvro.TEMPERATURE, operation, threshold))))
                .hasSize(matches ? 1 : 0);
    }

    @Test
    void requiresEveryConditionAndRejectsEmptyMissingOrIncompatibleReadings() {
        var match = scenario(ConditionTypeAvro.TEMPERATURE, ConditionOperationAvro.EQUALS, 20);
        var mismatch = new ConditionDefinition("missing", ConditionTypeAvro.SWITCH, ConditionOperationAvro.EQUALS, 1);
        var snapshot = new SensorsSnapshotAvro("hub", TIME,
                Map.of("sensor", new SensorStateAvro(TIME, new TemperatureSensorAvro(20, 68))));
        assertThat(evaluator.evaluate(snapshot, List.of(
                new ScenarioDefinition("and", List.of(match.conditions().getFirst(), mismatch), match.actions()),
                new ScenarioDefinition("empty", List.of(), match.actions()),
                scenario(ConditionTypeAvro.MOTION, ConditionOperationAvro.EQUALS, 1))))
                .isEmpty();
    }

    @Test
    void executesAllActionsOfIndependentMatchingScenariosOnEverySnapshot() {
        var first = scenario(ConditionTypeAvro.TEMPERATURE, ConditionOperationAvro.LOWER_THAN, 25);
        var second = new ScenarioDefinition("second", first.conditions(), List.of(
                new ActionDefinition("fan", ActionTypeAvro.INVERSE, null),
                new ActionDefinition("ac", ActionTypeAvro.SET_VALUE, 18)));
        var snapshot = new SensorsSnapshotAvro("hub", TIME,
                Map.of("sensor", new SensorStateAvro(TIME, new TemperatureSensorAvro(20, 68))));
        var result = evaluator.evaluate(snapshot, List.of(first, second));
        assertThat(result).hasSize(3);
        assertThat(result.get(1).action().value()).isNull();
        assertThat(evaluator.evaluate(snapshot, List.of(first, second))).isEqualTo(result);
    }

    private ScenarioDefinition scenario(ConditionTypeAvro type, ConditionOperationAvro operation, int value) {
        return new ScenarioDefinition("scenario", List.of(new ConditionDefinition("sensor", type, operation, value)),
                List.of(new ActionDefinition("heater", ActionTypeAvro.ACTIVATE, null)));
    }
}
