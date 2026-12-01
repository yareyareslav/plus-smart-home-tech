package ru.yandex.practicum.aggregator;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.yandex.practicum.kafka.telemetry.event.SensorEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.SensorsSnapshotAvro;
import ru.yandex.practicum.kafka.telemetry.event.SwitchSensorAvro;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AggregationStarterTest {
    @SuppressWarnings("unchecked")
    private final Consumer<String, SensorEventAvro> consumer = mock(Consumer.class);
    @SuppressWarnings("unchecked")
    private final Producer<String, SensorsSnapshotAvro> producer = mock(Producer.class);
    private final TopicPartition partition = new TopicPartition("sensors", 0);

    private AggregationStarter starter() {
        return new AggregationStarter(consumer, producer, new SnapshotService(),
                "sensors", "snapshots", Duration.ofMillis(1));
    }

    private ConsumerRecords<String, SensorEventAvro> records() {
        var event = SnapshotServiceTest.event("hub", "sensor", Instant.ofEpochMilli(1234),
                new SwitchSensorAvro(true));
        return new ConsumerRecords<>(Map.of(partition, List.of(
                new ConsumerRecord<>("sensors", 0, 0, null, event),
                new ConsumerRecord<>("sensors", 0, 1, null, event))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishesOnlyChangesThenCommitsAndClosesClients() {
        when(consumer.poll(any(Duration.class))).thenReturn(records()).thenThrow(new WakeupException());
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        starter().start();

        ArgumentCaptor<ProducerRecord<String, SensorsSnapshotAvro>> sent =
                ArgumentCaptor.forClass(ProducerRecord.class);
        var order = inOrder(producer, consumer);
        order.verify(consumer).subscribe(List.of("sensors"));
        order.verify(consumer).poll(any(Duration.class));
        order.verify(producer).send(sent.capture());
        order.verify(consumer).commitSync(Map.of(partition, new OffsetAndMetadata(2)));
        order.verify(consumer).poll(any(Duration.class));
        order.verify(producer).flush();
        order.verify(consumer).close();
        order.verify(producer).close();
        assertThat(sent.getValue().topic()).isEqualTo("snapshots");
        assertThat(sent.getValue().key()).isEqualTo("hub");
        assertThat(sent.getValue().timestamp()).isEqualTo(1234L);
    }

    @Test
    void doesNotCommitFailedPublication() {
        when(consumer.poll(any(Duration.class))).thenReturn(records());
        when(producer.send(any())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("unavailable")));

        assertThatThrownBy(() -> starter().start()).isInstanceOf(IllegalStateException.class);

        verify(consumer, never()).commitSync(any(Map.class));
        verify(producer).flush();
        verify(consumer).close();
        verify(producer).close();
    }

    @Test
    void closesBothClientsEvenWhenFlushFails() {
        when(consumer.poll(any(Duration.class))).thenThrow(new WakeupException());
        org.mockito.Mockito.doThrow(new IllegalStateException("flush failed")).when(producer).flush();

        assertThatThrownBy(() -> starter().start()).isInstanceOf(IllegalStateException.class);

        verify(consumer).close();
        verify(producer).close();
    }
}
