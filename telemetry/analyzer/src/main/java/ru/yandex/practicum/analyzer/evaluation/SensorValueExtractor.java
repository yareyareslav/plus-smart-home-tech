package ru.yandex.practicum.analyzer.evaluation;

import org.springframework.stereotype.Component;
import ru.yandex.practicum.kafka.telemetry.event.ClimateSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.LightSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.MotionSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.SwitchSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.TemperatureSensorAvro;

import java.util.OptionalInt;

@Component
public class SensorValueExtractor {
    public OptionalInt extract(ConditionTypeAvro type, Object data) {
        return switch (type) {
            case MOTION -> data instanceof MotionSensorAvro sensor
                    ? OptionalInt.of(sensor.getMotion() ? 1 : 0) : OptionalInt.empty();
            case SWITCH -> data instanceof SwitchSensorAvro sensor
                    ? OptionalInt.of(sensor.getState() ? 1 : 0) : OptionalInt.empty();
            case LUMINOSITY -> data instanceof LightSensorAvro sensor
                    ? OptionalInt.of(sensor.getLuminosity()) : OptionalInt.empty();
            case TEMPERATURE -> switch (data) {
                case TemperatureSensorAvro sensor -> OptionalInt.of(sensor.getTemperatureC());
                case ClimateSensorAvro sensor -> OptionalInt.of(sensor.getTemperatureC());
                case null, default -> OptionalInt.empty();
            };
            case CO2LEVEL -> data instanceof ClimateSensorAvro sensor
                    ? OptionalInt.of(sensor.getCo2Level()) : OptionalInt.empty();
            case HUMIDITY -> data instanceof ClimateSensorAvro sensor
                    ? OptionalInt.of(sensor.getHumidity()) : OptionalInt.empty();
        };
    }
}
