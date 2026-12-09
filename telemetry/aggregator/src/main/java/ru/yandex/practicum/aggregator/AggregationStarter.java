package ru.yandex.practicum.aggregator;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.kafka.telemetry.event.SensorEventAvro;
import ru.yandex.practicum.kafka.telemetry.event.SensorsSnapshotAvro;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

@Component
public class AggregationStarter {
    private static final Logger log = LoggerFactory.getLogger(AggregationStarter.class);
    private final Consumer<String, SensorEventAvro> consumer;
    private final Producer<String, SensorsSnapshotAvro> producer;
    private final SnapshotService snapshotService;
    private final String sensorsTopic;
    private final String snapshotsTopic;
    private final Duration pollTimeout;

    public AggregationStarter(Consumer<String, SensorEventAvro> consumer,
                              Producer<String, SensorsSnapshotAvro> producer,
                              SnapshotService snapshotService,
                              @Value("${aggregator.kafka.topics.sensors}") String sensorsTopic,
                              @Value("${aggregator.kafka.topics.snapshots}") String snapshotsTopic,
                              @Value("${aggregator.kafka.poll-timeout}") Duration pollTimeout) {
        this.consumer = consumer;
        this.producer = producer;
        this.snapshotService = snapshotService;
        this.sensorsTopic = sensorsTopic;
        this.snapshotsTopic = snapshotsTopic;
        this.pollTimeout = pollTimeout;
    }

    public void start() {
        CountDownLatch closed = new CountDownLatch(1);
        Thread shutdownHook = new Thread(() -> {
            consumer.wakeup();
            try {
                closed.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }, "aggregator-shutdown");

        Runtime.getRuntime().addShutdownHook(shutdownHook);
        Map<TopicPartition, OffsetAndMetadata> offsets = new HashMap<>();

        try {
            consumer.subscribe(List.of(sensorsTopic));
            
            while (!Thread.currentThread().isInterrupted()) {
                var records = consumer.poll(pollTimeout);
                for (var record : records) {
                    if (record.value() != null) {
                        var snapshot = snapshotService.updateState(record.value());
                        if (snapshot.isPresent()) {
                            var value = snapshot.get();
                            producer.send(new ProducerRecord<>(snapshotsTopic, null,
                                    value.getTimestamp().toEpochMilli(), value.getHubId(), value)).get();
                        }
                    }
                    offsets.put(new TopicPartition(record.topic(), record.partition()),
                            new OffsetAndMetadata(record.offset() + 1));
                }
                if (!offsets.isEmpty()) {
                    consumer.commitSync(Map.copyOf(offsets));
                    offsets.clear();
                }
            }
        } catch (WakeupException ignored) {
            log.info("Stopping aggregation");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to aggregate sensor events", exception);
        } finally {
            try {
                producer.flush();
                if (!offsets.isEmpty()) {
                    consumer.commitSync(Map.copyOf(offsets));
                }
            } finally {
                try {
                    consumer.close();
                } finally {
                    try {
                        producer.close();
                    } finally {
                        closed.countDown();
                        try {
                            Runtime.getRuntime().removeShutdownHook(shutdownHook);
                        } catch (IllegalStateException ignored) {
                            log.debug("JVM shutdown is already in progress");
                        }
                    }
                }
            }
        }
    }
}
