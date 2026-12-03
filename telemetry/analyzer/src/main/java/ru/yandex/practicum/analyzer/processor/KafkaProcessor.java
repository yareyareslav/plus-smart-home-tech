package ru.yandex.practicum.analyzer.processor;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties.ConsumerSettings;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public abstract class KafkaProcessor<T> implements Runnable {
    private static final Logger log = LoggerFactory.getLogger(KafkaProcessor.class);
    private final Consumer<String, T> consumer;
    private final ConsumerSettings settings;
    private final AtomicBoolean stopping = new AtomicBoolean();

    protected KafkaProcessor(Consumer<String, T> consumer, ConsumerSettings settings) {
        this.consumer = consumer;
        this.settings = settings;
    }

    @Override
    public final void run() {
        try {
            if (stopping.get()) return;
            consumer.subscribe(List.of(settings.topic()));
            while (!stopping.get()) {
                for (var record : consumer.poll(settings.pollTimeout())) {
                    if (stopping.get()) break;
                    try {
                        if (record.value() == null) {
                            throw new IllegalArgumentException("Unexpected null event");
                        }
                        process(record.value());
                        consumer.commitSync(Map.of(new TopicPartition(record.topic(), record.partition()),
                                new OffsetAndMetadata(record.offset() + 1)));
                    } catch (WakeupException exception) {
                        throw exception;
                    } catch (RuntimeException exception) {
                        throw new IllegalStateException("Failed to process " + location(record), exception);
                    }
                }
            }
        } catch (WakeupException exception) {
            if (!stopping.get()) throw exception;
        } finally {
            consumer.close();
            log.info("Consumer for {} closed", settings.topic());
        }
    }

    public final void stop() {
        if (stopping.compareAndSet(false, true)) {
            consumer.wakeup();
        }
    }

    private String location(ConsumerRecord<String, T> record) {
        return record.topic() + " partition=" + record.partition() + " offset=" + record.offset();
    }

    protected final boolean isStopping() {
        return stopping.get();
    }

    protected abstract void process(T value);
}
