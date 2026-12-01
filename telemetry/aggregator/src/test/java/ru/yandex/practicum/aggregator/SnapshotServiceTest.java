package ru.yandex.practicum.aggregator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import ru.yandex.practicum.kafka.telemetry.event.ClimateSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.LightSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.MotionSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.SensorEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.SwitchSensorAvro;
import ru.yandex.practicum.kafka.telemetry.event.TemperatureSensorAvro;

import java.time.Instant;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class SnapshotServiceTest {
    private final SnapshotService service = new SnapshotService();
    private static final Instant TIME = Instant.parse("2026-01-01T12:00:00Z");

    static Stream<Object> payloads() {
        return Stream.of(new ClimateSensorAvro(20, 40, 600), new LightSensorAvro(90, 15),
                new MotionSensorAvro(80, true, 220), new SwitchSensorAvro(true),
                new TemperatureSensorAvro(20, 68));
    }

    @ParameterizedTest
    @MethodSource("payloads")
    void createsSnapshotForEverySensorType(Object payload) {
        var snapshot = service.updateState(event("hub", "sensor", TIME, payload)).orElseThrow();
        assertThat(snapshot.getHubId()).isEqualTo("hub");
        assertThat(snapshot.getTimestamp()).isEqualTo(TIME);
        assertThat(snapshot.getSensorsState()).hasSize(1);
        assertThat(snapshot.getSensorsState().get("sensor").getData()).isEqualTo(payload);
        assertThat(snapshot.getSensorsState().get("sensor").getTimestamp()).isEqualTo(TIME);
    }

    @Test
    void keepsSensorsAndHubsIndependent() {
        service.updateState(event("one", "a", TIME, new SwitchSensorAvro(true)));
        service.updateState(event("two", "a", TIME, new SwitchSensorAvro(false)));
        var snapshot = service.updateState(event("one", "b", TIME.plusSeconds(1),
                new LightSensorAvro(90, 10))).orElseThrow();
        assertThat(snapshot.getSensorsState()).containsOnlyKeys("a", "b");
        assertThat(snapshot.getSensorsState().get("a").getData()).isEqualTo(new SwitchSensorAvro(true));
        assertThat(snapshot.getTimestamp()).isEqualTo(TIME.plusSeconds(1));
    }

    @Test
    void ignoresDuplicatesUnchangedReadingsAndOlderEvents() {
        var initial = event("hub", "sensor", TIME, new SwitchSensorAvro(true));
        var snapshot = service.updateState(initial).orElseThrow();
        assertThat(service.updateState(initial)).isEmpty();
        assertThat(service.updateState(event("hub", "sensor", TIME.plusSeconds(10),
                new SwitchSensorAvro(true)))).isEmpty();
        assertThat(service.updateState(event("hub", "sensor", TIME.minusSeconds(1),
                new SwitchSensorAvro(false)))).isEmpty();
        assertThat(snapshot.getTimestamp()).isEqualTo(TIME);
        assertThat(snapshot.getSensorsState().get("sensor").getTimestamp()).isEqualTo(TIME);
    }

    @Test
    void updatesChangedReadingsIncludingEqualTimestamps() {
        service.updateState(event("hub", "sensor", TIME, new SwitchSensorAvro(true)));
        var changed = service.updateState(event("hub", "sensor", TIME,
                new SwitchSensorAvro(false))).orElseThrow();
        assertThat(changed.getSensorsState().get("sensor").getData()).isEqualTo(new SwitchSensorAvro(false));
        var later = service.updateState(event("hub", "sensor", TIME.plusSeconds(1),
                new SwitchSensorAvro(true))).orElseThrow();
        assertThat(later.getTimestamp()).isEqualTo(TIME.plusSeconds(1));
    }

    @Test
    void comparesTimestampAgainstTheSensorRatherThanTheHub() {
        service.updateState(event("hub", "a", TIME, new SwitchSensorAvro(true)));
        service.updateState(event("hub", "b", TIME.plusSeconds(20), new SwitchSensorAvro(true)));
        var snapshot = service.updateState(event("hub", "a", TIME.plusSeconds(10),
                new SwitchSensorAvro(false))).orElseThrow();
        assertThat(snapshot.getTimestamp()).isEqualTo(TIME.plusSeconds(10));
        assertThat(snapshot.getSensorsState().get("b").getTimestamp()).isEqualTo(TIME.plusSeconds(20));
    }

    static SensorEventAvro event(String hub, String id, Instant timestamp, Object payload) {
        return new SensorEventAvro(id, hub, timestamp, payload);
    }
}
