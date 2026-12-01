package ru.yandex.practicum.collector.events.mapper;

import com.google.protobuf.Timestamp;
import ru.yandex.practicum.grpc.telemetry.event.DeviceActionProto;
import ru.yandex.practicum.grpc.telemetry.event.HubEventProto;
import ru.yandex.practicum.grpc.telemetry.event.ScenarioConditionProto;
import ru.yandex.practicum.grpc.telemetry.event.SensorEventProto;
import ru.yandex.practicum.kafka.telemetry.event.ActionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.ClimateSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionOperationAvro;
import ru.yandex.practicum.kafka.telemetry.event.ConditionTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceActionAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceAddedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceRemovedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.DeviceTypeAvro;
import ru.yandex.practicum.kafka.telemetry.event.HubEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.LightSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.MotionSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioAddedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioConditionAvro;
import ru.yandex.practicum.kafka.telemetry.event.ScenarioRemovedEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.SensorEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.SwitchSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.TemperatureSensorAvro;

import java.time.Instant;

public final class GrpcEventMapper {
    private GrpcEventMapper() {
    }

    public static SensorEventAvro toAvro(SensorEventProto event) {
        requireIdentifier(event.getId(), "id");
        requireIdentifier(event.getHubId(), "hubId");
        if (!event.hasTimestamp()) {
            throw new IllegalArgumentException("timestamp is required");
        }
        Object payload = switch (event.getPayloadCase()) {
            case MOTION_SENSOR -> {
                var source = event.getMotionSensor();
                yield new MotionSensorAvro(source.getLinkQuality(), source.getMotion(), source.getVoltage());
            }
            case TEMPERATURE_SENSOR -> {
                var source = event.getTemperatureSensor();
                yield new TemperatureSensorAvro(source.getTemperatureC(), source.getTemperatureF());
            }
            case LIGHT_SENSOR -> {
                var source = event.getLightSensor();
                yield new LightSensorAvro(source.getLinkQuality(), source.getLuminosity());
            }
            case CLIMATE_SENSOR -> {
                var source = event.getClimateSensor();
                yield new ClimateSensorAvro(source.getTemperatureC(), source.getHumidity(), source.getCo2Level());
            }
            case SWITCH_SENSOR -> new SwitchSensorAvro(event.getSwitchSensor().getState());
            case PAYLOAD_NOT_SET -> throw new IllegalArgumentException("Sensor payload is required");
        };
        return new SensorEventAvro(event.getId(), event.getHubId(), toInstant(event.getTimestamp()), payload);
    }

    public static HubEventAvro toAvro(HubEventProto event) {
        requireIdentifier(event.getHubId(), "hubId");
        if (!event.hasTimestamp()) {
            throw new IllegalArgumentException("timestamp is required");
        }
        Object payload = switch (event.getPayloadCase()) {
            case DEVICE_ADDED -> {
                var source = event.getDeviceAdded();
                requireIdentifier(source.getId(), "device id");
                yield new DeviceAddedEventAvro(source.getId(), DeviceTypeAvro.valueOf(source.getType().name()));
            }
            case DEVICE_REMOVED -> {
                requireIdentifier(event.getDeviceRemoved().getId(), "device id");
                yield new DeviceRemovedEventAvro(event.getDeviceRemoved().getId());
            }
            case SCENARIO_ADDED -> {
                var source = event.getScenarioAdded();
                requireIdentifier(source.getName(), "scenario name");
                yield new ScenarioAddedEventAvro(source.getName(),
                        source.getConditionList().stream().map(GrpcEventMapper::toCondition).toList(),
                        source.getActionList().stream().map(GrpcEventMapper::toAction).toList());
            }
            case SCENARIO_REMOVED -> {
                requireIdentifier(event.getScenarioRemoved().getName(), "scenario name");
                yield new ScenarioRemovedEventAvro(event.getScenarioRemoved().getName());
            }
            case PAYLOAD_NOT_SET -> throw new IllegalArgumentException("Hub payload is required");
        };
        return new HubEventAvro(event.getHubId(), toInstant(event.getTimestamp()), payload);
    }

    private static ScenarioConditionAvro toCondition(ScenarioConditionProto source) {
        requireIdentifier(source.getSensorId(), "condition sensorId");
        Object value = switch (source.getValueCase()) {
            case BOOL_VALUE -> source.getBoolValue();
            case INT_VALUE -> source.getIntValue();
            case VALUE_NOT_SET -> null;
        };
        return new ScenarioConditionAvro(source.getSensorId(), ConditionTypeAvro.valueOf(source.getType().name()),
                ConditionOperationAvro.valueOf(source.getOperation().name()), value);
    }

    private static DeviceActionAvro toAction(DeviceActionProto source) {
        requireIdentifier(source.getSensorId(), "action sensorId");
        return new DeviceActionAvro(source.getSensorId(), ActionTypeAvro.valueOf(source.getType().name()),
                source.hasValue() ? source.getValue() : null);
    }

    private static Instant toInstant(Timestamp timestamp) {
        if (timestamp.getSeconds() < -62135596800L || timestamp.getSeconds() > 253402300799L
                || timestamp.getNanos() < 0 || timestamp.getNanos() > 999999999) {
            throw new IllegalArgumentException("Invalid timestamp");
        }
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }

    private static void requireIdentifier(String value, String field) {
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
    }
}
