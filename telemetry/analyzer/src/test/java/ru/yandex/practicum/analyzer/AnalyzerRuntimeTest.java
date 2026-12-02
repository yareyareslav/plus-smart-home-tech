package ru.yandex.practicum.analyzer;

import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import ru.yandex.practicum.analyzer.processor.AnalyzerRuntime;
import ru.yandex.practicum.analyzer.processor.hubevent.HubEventProcessor;
import ru.yandex.practicum.analyzer.processor.snapshot.SnapshotProcessor;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AnalyzerRuntimeTest {
    @Test
    void stopsAndWaitsForBothWorkers() throws Exception {
        var hubs = mock(HubEventProcessor.class);
        var snapshots = mock(SnapshotProcessor.class);
        var context = mock(ConfigurableApplicationContext.class);
        var started = new CountDownLatch(2);
        var stopped = new CountDownLatch(1);
        doAnswer(call -> { started.countDown(); stopped.await(); return null; }).when(hubs).run();
        doAnswer(call -> { started.countDown(); stopped.await(); return null; }).when(snapshots).run();
        doAnswer(call -> { stopped.countDown(); return null; }).when(hubs).stop();
        var runtime = new AnalyzerRuntime(hubs, snapshots, context, Duration.ofSeconds(2));
        try {
            runtime.start();
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            runtime.stop();
        }
        assertThat(runtime.isRunning()).isFalse();
        verify(hubs).stop();
        verify(snapshots).stop();
        verify(context, never()).close();
    }

    @Test
    void workerFailureStopsTheOtherWorkerAndClosesContext() throws Exception {
        var hubs = mock(HubEventProcessor.class);
        var snapshots = mock(SnapshotProcessor.class);
        var context = mock(ConfigurableApplicationContext.class);
        var stopped = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        doThrow(new IllegalStateException("consumer failed")).when(hubs).run();
        doAnswer(call -> { stopped.await(); return null; }).when(snapshots).run();
        doAnswer(call -> { stopped.countDown(); return null; }).when(snapshots).stop();
        var runtime = new AnalyzerRuntime(hubs, snapshots, context, Duration.ofSeconds(2));
        doAnswer(call -> { runtime.stop(); closed.countDown(); return null; }).when(context).close();
        try {
            runtime.start();
            assertThat(closed.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            runtime.stop();
        }
        assertThat(runtime.isRunning()).isFalse();
        verify(context, atLeastOnce()).close();
        verify(snapshots, atLeastOnce()).stop();
    }
}
