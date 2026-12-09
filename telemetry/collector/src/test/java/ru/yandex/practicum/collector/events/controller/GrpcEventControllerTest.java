package ru.yandex.practicum.collector.events.controller;

import com.google.protobuf.Empty;
import com.google.protobuf.Timestamp;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import ru.yandex.practicum.collector.events.kafka.producer.EventProducer;
import ru.yandex.practicum.grpc.telemetry.collector.CollectorControllerGrpc;
import ru.yandex.practicum.grpc.telemetry.event.ActionTypeProto;
import ru.yandex.practicum.grpc.telemetry.event.ClimateSensorProto;
import ru.yandex.practicum.grpc.telemetry.event.ConditionOperationProto;
import ru.yandex.practicum.grpc.telemetry.event.ConditionTypeProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceActionProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceAddedEventProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceRemovedEventProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceTypeProto;
import ru.yandex.practicum.grpc.telemetry.event.HubEventProto;
import ru.yandex.practicum.grpc.telemetry.event.LightSensorProto;
import ru.yandex.practicum.grpc.telemetry.event.MotionSensorProto;
import ru.yandex.practicum.grpc.telemetry.event.ScenarioAddedEventProto;
import ru.yandex.practicum.grpc.telemetry.event.ScenarioConditionProto;
import ru.yandex.practicum.grpc.telemetry.event.ScenarioRemovedEventProto;
import ru.yandex.practicum.grpc.telemetry.event.SensorEventProto;
import ru.yandex.practicum.grpc.telemetry.event.SwitchSensorProto;
import ru.yandex.practicum.grpc.telemetry.event.TemperatureSensorProto;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "grpc.server.port=-1",
        "grpc.server.in-process-name=collector-test",
        "grpc.client.collector-test.address=in-process:collector-test"
})
class GrpcEventControllerTest {
    private static final Instant TIME = Instant.parse("2026-09-30T12:00:00.123456789Z");
    private static final Timestamp TIMESTAMP = Timestamp.newBuilder()
            .setSeconds(TIME.getEpochSecond()).setNanos(TIME.getNano()).build();

    @MockBean
    private EventProducer producer;

    @GrpcClient("collector-test")
    private CollectorControllerGrpc.CollectorControllerBlockingStub client;

    @Test
    void shouldExposeHubRouterServiceName() {
        assertThat(CollectorControllerGrpc.SERVICE_NAME)
                .isEqualTo("telemetry.service.collector.CollectorController");
    }

    @ParameterizedTest
    @MethodSource("sensorEvents")
    void shouldPublishSensorEvent(SensorEventProto request, Object expectedPayload) {
        assertThat(client.withDeadlineAfter(5, TimeUnit.SECONDS).collectSensorEvent(request))
                .isEqualTo(Empty.getDefaultInstance());

        var captor = ArgumentCaptor.forClass(SensorEventAvro.class);
        verify(producer).sendSensorEvent(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new SensorEventAvro(
                "sensor-1", "hub-1", TIME.truncatedTo(ChronoUnit.MILLIS), expectedPayload));
    }

    @ParameterizedTest
    @MethodSource("hubEvents")
    void shouldPublishHubEvent(HubEventProto request, Object expectedPayload) {
        assertThat(client.withDeadlineAfter(5, TimeUnit.SECONDS).collectHubEvent(request))
                .isEqualTo(Empty.getDefaultInstance());

        var captor = ArgumentCaptor.forClass(HubEventAvro.class);
        verify(producer).sendHubEvent(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new HubEventAvro(
                "hub-1", TIME.truncatedTo(ChronoUnit.MILLIS), expectedPayload));
    }

    @ParameterizedTest
    @MethodSource("invalidSensorEvents")
    void shouldRejectInvalidSensorEvent(SensorEventProto request) {
        var error = assertThrows(StatusRuntimeException.class,
                () -> client.withDeadlineAfter(5, TimeUnit.SECONDS).collectSensorEvent(request));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        verifyNoInteractions(producer);
    }

    @ParameterizedTest
    @MethodSource("invalidHubEvents")
    void shouldRejectInvalidHubEvent(HubEventProto request) {
        var error = assertThrows(StatusRuntimeException.class,
                () -> client.withDeadlineAfter(5, TimeUnit.SECONDS).collectHubEvent(request));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        verifyNoInteractions(producer);
    }

    @Test
    void shouldReportSensorPublicationFailure() {
        doThrow(new IllegalStateException("Kafka unavailable")).when(producer).sendSensorEvent(any());

        var error = assertThrows(StatusRuntimeException.class, () -> client.withDeadlineAfter(5, TimeUnit.SECONDS)
                .collectSensorEvent(sensor().setSwitchSensor(SwitchSensorProto.getDefaultInstance()).build()));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
    }

    @Test
    void shouldReportHubPublicationFailure() {
        doThrow(new IllegalStateException("Kafka unavailable")).when(producer).sendHubEvent(any());

        var error = assertThrows(StatusRuntimeException.class, () -> client.withDeadlineAfter(5, TimeUnit.SECONDS)
                .collectHubEvent(hub().setDeviceRemoved(DeviceRemovedEventProto.newBuilder().setId("sensor-1"))
                        .build()));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
    }

    private static Stream<Arguments> sensorEvents() {
        return Stream.of(
                Arguments.of(sensor().setMotionSensor(MotionSensorProto.newBuilder()
                        .setLinkQuality(80).setMotion(true).setVoltage(220)).build(),
                        new MotionSensorAvro(80, true, 220)),
                Arguments.of(sensor().setTemperatureSensor(TemperatureSensorProto.newBuilder()
                        .setTemperatureC(-10).setTemperatureF(14)).build(), new TemperatureSensorAvro(-10, 14)),
                Arguments.of(sensor().setLightSensor(LightSensorProto.newBuilder()
                        .setLinkQuality(90).setLuminosity(500)).build(), new LightSensorAvro(90, 500)),
                Arguments.of(sensor().setClimateSensor(ClimateSensorProto.newBuilder()
                        .setTemperatureC(20).setHumidity(45).setCo2Level(600)).build(),
                        new ClimateSensorAvro(20, 45, 600)),
                Arguments.of(sensor().setSwitchSensor(SwitchSensorProto.newBuilder().setState(false)).build(),
                        new SwitchSensorAvro(false))
        );
    }

    private static Stream<Arguments> hubEvents() {
        var scenario = ScenarioAddedEventProto.newBuilder().setName("scenario")
                .addCondition(ScenarioConditionProto.newBuilder().setSensorId("sensor-1")
                        .setType(ConditionTypeProto.SWITCH).setOperation(ConditionOperationProto.EQUALS)
                        .setBoolValue(false))
                .addCondition(ScenarioConditionProto.newBuilder().setSensorId("sensor-2")
                        .setType(ConditionTypeProto.TEMPERATURE).setOperation(ConditionOperationProto.LOWER_THAN)
                        .setIntValue(-10))
                .addCondition(ScenarioConditionProto.newBuilder().setSensorId("sensor-3")
                        .setType(ConditionTypeProto.MOTION))
                .addAction(DeviceActionProto.newBuilder().setSensorId("sensor-1").setType(ActionTypeProto.ACTIVATE))
                .addAction(DeviceActionProto.newBuilder().setSensorId("sensor-2")
                        .setType(ActionTypeProto.SET_VALUE).setValue(0));
        var expected = new ScenarioAddedEventAvro("scenario", List.of(
                new ScenarioConditionAvro("sensor-1", ConditionTypeAvro.SWITCH, ConditionOperationAvro.EQUALS, false),
                new ScenarioConditionAvro("sensor-2", ConditionTypeAvro.TEMPERATURE,
                        ConditionOperationAvro.LOWER_THAN, -10),
                new ScenarioConditionAvro("sensor-3", ConditionTypeAvro.MOTION, ConditionOperationAvro.EQUALS, null)
        ), List.of(new DeviceActionAvro("sensor-1", ActionTypeAvro.ACTIVATE, null),
                new DeviceActionAvro("sensor-2", ActionTypeAvro.SET_VALUE, 0)));
        return Stream.of(
                Arguments.of(hub().setDeviceAdded(DeviceAddedEventProto.newBuilder()
                        .setId("sensor-1").setType(DeviceTypeProto.LIGHT_SENSOR)).build(),
                        new DeviceAddedEventAvro("sensor-1", DeviceTypeAvro.LIGHT_SENSOR)),
                Arguments.of(hub().setDeviceRemoved(DeviceRemovedEventProto.newBuilder().setId("sensor-1")).build(),
                        new DeviceRemovedEventAvro("sensor-1")),
                Arguments.of(hub().setScenarioAdded(scenario).build(), expected),
                Arguments.of(hub().setScenarioRemoved(ScenarioRemovedEventProto.newBuilder()
                        .setName("scenario")).build(), new ScenarioRemovedEventAvro("scenario"))
        );
    }

    private static Stream<SensorEventProto> invalidSensorEvents() {
        var valid = sensor().setSwitchSensor(SwitchSensorProto.getDefaultInstance()).build();
        return Stream.of(sensor().build(), valid.toBuilder().clearId().build(),
                valid.toBuilder().setHubId(" ").build(), valid.toBuilder().clearTimestamp().build(),
                valid.toBuilder().setTimestamp(TIMESTAMP.toBuilder().setNanos(-1)).build());
    }

    private static Stream<HubEventProto> invalidHubEvents() {
        var valid = hub().setDeviceAdded(DeviceAddedEventProto.newBuilder().setId("sensor-1")).build();
        return Stream.of(hub().build(), valid.toBuilder().clearHubId().build(),
                valid.toBuilder().clearTimestamp().build(),
                valid.toBuilder().setDeviceAdded(valid.getDeviceAdded().toBuilder().setTypeValue(999)).build());
    }

    private static SensorEventProto.Builder sensor() {
        return SensorEventProto.newBuilder().setId("sensor-1").setHubId("hub-1").setTimestamp(TIMESTAMP);
    }

    private static HubEventProto.Builder hub() {
        return HubEventProto.newBuilder().setHubId("hub-1").setTimestamp(TIMESTAMP);
    }
}
