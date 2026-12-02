package ru.yandex.practicum.analyzer;

import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties.ConsumerSettings;
import ru.yandex.practicum.analyzer.processor.KafkaProcessor;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KafkaProcessorTest {
    private static final TopicPartition PARTITION = new TopicPartition("events", 0);

    @Test
    void commitsOnlySuccessfullyProcessedRecordsAndClosesOnFailure() {
        var consumer = consumer();
        var processed = new ArrayList<String>();
        var processor = new KafkaProcessor<String>(consumer, settings()) {
            @Override
            protected void process(String value) {
                if (value.equals("bad")) throw new IllegalArgumentException("failure");
                processed.add(value);
            }
        };
        consumer.schedulePollTask(() -> {
            consumer.rebalance(List.of(PARTITION));
            consumer.addRecord(new ConsumerRecord<>("events", 0, 0, "hub", "good"));
            consumer.addRecord(new ConsumerRecord<>("events", 0, 1, "hub", "bad"));
            consumer.addRecord(new ConsumerRecord<>("events", 0, 2, "hub", "later"));
        });
        assertThatThrownBy(processor::run).hasMessageContaining("offset=1");
        assertThat(processed).containsExactly("good");
        assertThat(consumer.commits).containsExactly(Map.of(PARTITION, new OffsetAndMetadata(1)));
        assertThat(consumer.closed()).isTrue();
    }

    @Test
    void stopsViaWakeupAndClosesConsumer() {
        var consumer = consumer();
        var processor = new KafkaProcessor<String>(consumer, settings()) {
            @Override
            protected void process(String value) {
            }
        };
        consumer.schedulePollTask(processor::stop);
        processor.run();
        assertThat(consumer.closed()).isTrue();
        assertThat(consumer.commits).isEmpty();
    }

    @Test
    void stopBeforeStartAlsoClosesConsumer() {
        var consumer = consumer();
        var processor = new KafkaProcessor<String>(consumer, settings()) {
            @Override
            protected void process(String value) {
            }
        };
        processor.stop();
        processor.run();
        assertThat(consumer.closed()).isTrue();
    }

    private RecordingConsumer consumer() {
        var consumer = new RecordingConsumer();
        consumer.updateBeginningOffsets(Map.of(PARTITION, 0L));
        return consumer;
    }

    private ConsumerSettings settings() {
        return new ConsumerSettings("events", Duration.ofMillis(1), Map.of());
    }

    private static class RecordingConsumer extends MockConsumer<String, String> {
        final List<Map<TopicPartition, OffsetAndMetadata>> commits = new ArrayList<>();

        RecordingConsumer() {
            super(OffsetResetStrategy.EARLIEST);
        }

        @Override
        public synchronized void commitSync(Map<TopicPartition, OffsetAndMetadata> offsets) {
            commits.add(Map.copyOf(offsets));
            super.commitSync(offsets);
        }
    }
}
