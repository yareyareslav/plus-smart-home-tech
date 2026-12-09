package ru.yandex.practicum.aggregator;

import org.apache.kafka.common.errors.SerializationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import ru.yandex.practicum.kafka.serialization.KafkaGeneralAvroSerializer;
import ru.yandex.practicum.kafka.serialization.SensorEventDeserializer;
import ru.yandex.practicum.kafka.serialization.SensorsSnapshotDeserializer;

import java.time.Instant;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AvroSerializationTest {
    private final KafkaGeneralAvroSerializer serializer = new KafkaGeneralAvroSerializer();

    static Stream<Object> payloads() {
        return SnapshotServiceTest.payloads();
    }

    @ParameterizedTest
    @MethodSource("payloads")
    void roundTripsEventsAndSnapshotsForAllPayloads(Object payload) {
        var event = SnapshotServiceTest.event("hub", "sensor", Instant.ofEpochMilli(123456789), payload);
        var restored = new SensorEventDeserializer().deserialize("sensors", serializer.serialize("sensors", event));
        assertThat(restored).isEqualTo(event);
        var snapshot = new SnapshotService().updateState(restored).orElseThrow();
        assertThat(new SensorsSnapshotDeserializer().deserialize("snapshots",
                serializer.serialize("snapshots", snapshot))).isEqualTo(snapshot);
    }

    @Test
    void handlesNullAndEmptyInput() {
        var deserializer = new SensorEventDeserializer();
        assertThat(deserializer.deserialize("sensors", null)).isNull();
        assertThat(deserializer.deserialize("sensors", new byte[0])).isNull();
    }

    @Test
    void wrapsMalformedInputInKafkaSerializationException() {
        assertThatThrownBy(() -> new SensorEventDeserializer().deserialize("sensors", new byte[]{1}))
                .isInstanceOf(SerializationException.class);
    }
}
