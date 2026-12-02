package ru.yandex.practicum.analyzer.processor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.analyzer.processor.hubevent.HubEventProcessor;
import ru.yandex.practicum.analyzer.processor.snapshot.SnapshotProcessor;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class AnalyzerRuntime implements SmartLifecycle {
    private static final Logger log = LoggerFactory.getLogger(AnalyzerRuntime.class);
    private final List<KafkaProcessor<?>> processors;
    private final ConfigurableApplicationContext context;
    private final Duration shutdownTimeout;
    private final AtomicBoolean running = new AtomicBoolean();
    private List<Thread> threads = List.of();

    public AnalyzerRuntime(HubEventProcessor hubs, SnapshotProcessor snapshots,
                           ConfigurableApplicationContext context,
                           @Value("${analyzer.shutdown-timeout:30s}") Duration shutdownTimeout) {
        if (shutdownTimeout.isNegative() || shutdownTimeout.isZero()) {
            throw new IllegalArgumentException("Shutdown timeout must be positive");
        }
        this.processors = List.of(hubs, snapshots);
        this.context = context;
        this.shutdownTimeout = shutdownTimeout;
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) return;
        threads = processors.stream().map(processor -> new Thread(() -> {
            try {
                processor.run();
            } catch (Throwable exception) {
                log.error("Analyzer processor stopped with an error", exception);
            } finally {
                if (running.get()) {
                    processors.forEach(KafkaProcessor::stop);
                    new Thread(context::close, "analyzer-failure-shutdown").start();
                }
            }
        }, processor.getClass().getSimpleName())).toList();
        threads.forEach(Thread::start);
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        processors.forEach(KafkaProcessor::stop);
        long end = System.nanoTime() + shutdownTimeout.toNanos();
        for (Thread thread : threads) {
            if (thread == Thread.currentThread()) continue;
            long remaining = end - System.nanoTime();
            if (remaining <= 0) {
                log.error("Analyzer shutdown timed out");
                break;
            }
            try {
                thread.join(Math.max(1, Duration.ofNanos(remaining).toMillis()));
                if (thread.isAlive()) log.error("Processor {} did not stop within the timeout", thread.getName());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
