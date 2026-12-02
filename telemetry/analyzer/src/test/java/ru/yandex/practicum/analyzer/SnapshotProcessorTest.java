package ru.yandex.practicum.analyzer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import ru.yandex.practicum.analyzer.client.HubRouterClient;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties.ConsumerSettings;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ActionDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ConditionDefinition;
import ru.yandex.practicum.analyzer.evaluation.ScenarioEvaluator;
import ru.yandex.practicum.analyzer.evaluation.SensorValueExtractor;
import ru.yandex.practicum.analyzer.processor.snapshot.SnapshotProcessor;
import ru.yandex.practicum.analyzer.service.ScenarioService;
import ru.yandex.practicum.kafka.telemetry.event.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SnapshotProcessorTest {
    @Test
    void commitsSnapshotOnlyAfterAllRpcCallsSucceed() {
        var consumer = spy(new MockConsumer<String, SensorsSnapshotAvro>(OffsetResetStrategy.EARLIEST));
        var service = mock(ScenarioService.class);
        var client = mock(HubRouterClient.class);
        var processor = processor(consumer, service, client);
        queueSnapshot(consumer);
        consumer.schedulePollTask(processor::stop);
        processor.run();
        var order = inOrder(client, consumer);
        order.verify(client, times(2)).send(any());
        order.verify(consumer).commitSync(Map.of(new TopicPartition("snapshots", 0), new OffsetAndMetadata(1)));
        assertThat(consumer.closed()).isTrue();
    }

    @Test
    void failedSecondActionLeavesSnapshotUncommitted() {
        var consumer = spy(new MockConsumer<String, SensorsSnapshotAvro>(OffsetResetStrategy.EARLIEST));
        var service = mock(ScenarioService.class);
        var client = mock(HubRouterClient.class);
        var processor = processor(consumer, service, client);
        doNothing().doThrow(new IllegalStateException("RPC failed")).when(client).send(any());
        queueSnapshot(consumer);
        assertThatThrownBy(processor::run).hasMessageContaining("offset=0");
        verify(consumer, never()).commitSync(anyMap());
        verify(client, times(2)).send(any());
        assertThat(consumer.closed()).isTrue();
    }

    private SnapshotProcessor processor(MockConsumer<String, SensorsSnapshotAvro> consumer,
                                        ScenarioService service, HubRouterClient client) {
        when(service.findByHubId("hub")).thenReturn(List.of(new ScenarioDefinition("warm",
                List.of(new ConditionDefinition("sensor", ConditionTypeAvro.TEMPERATURE,
                        ConditionOperationAvro.LOWER_THAN, 15)),
                List.of(new ActionDefinition("heater", ActionTypeAvro.ACTIVATE, null),
                        new ActionDefinition("heater", ActionTypeAvro.SET_VALUE, 22)))));
        var settings = new ConsumerSettings("snapshots", Duration.ofMillis(1), Map.of());
        return new SnapshotProcessor(consumer, new AnalyzerKafkaProperties("localhost:9092", settings, settings),
                service, new ScenarioEvaluator(new SensorValueExtractor()), client);
    }

    private void queueSnapshot(MockConsumer<String, SensorsSnapshotAvro> consumer) {
        var partition = new TopicPartition("snapshots", 0);
        consumer.updateBeginningOffsets(Map.of(partition, 0L));
        consumer.schedulePollTask(() -> {
            consumer.rebalance(List.of(partition));
            var time = Instant.parse("2026-01-01T00:00:00Z");
            var snapshot = new SensorsSnapshotAvro("hub", time,
                    Map.of("sensor", new SensorStateAvro(time, new TemperatureSensorAvro(10, 50))));
            consumer.addRecord(new ConsumerRecord<>("snapshots", 0, 0, "hub", snapshot));
        });
    }
}
