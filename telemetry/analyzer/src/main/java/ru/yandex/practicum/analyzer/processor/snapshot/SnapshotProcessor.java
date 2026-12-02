package ru.yandex.practicum.analyzer.processor.snapshot;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.errors.WakeupException;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.analyzer.client.HubRouterClient;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties;
import ru.yandex.practicum.analyzer.evaluation.ScenarioEvaluator;
import ru.yandex.practicum.analyzer.processor.KafkaProcessor;
import ru.yandex.practicum.analyzer.service.ScenarioService;
import ru.yandex.practicum.kafka.telemetry.event.SensorsSnapshotAvro;

@Component
public class SnapshotProcessor extends KafkaProcessor<SensorsSnapshotAvro> {
    private final ScenarioService service;
    private final ScenarioEvaluator evaluator;
    private final HubRouterClient client;

    public SnapshotProcessor(Consumer<String, SensorsSnapshotAvro> consumer, AnalyzerKafkaProperties settings,
                             ScenarioService service, ScenarioEvaluator evaluator, HubRouterClient client) {
        super(consumer, settings.snapshots());
        this.service = service;
        this.evaluator = evaluator;
        this.client = client;
    }

    @Override
    protected void process(SensorsSnapshotAvro snapshot) {
        try {
            var commands = evaluator.evaluate(snapshot, service.findByHubId(snapshot.getHubId()));
            for (var command : commands) {
                if (isStopping()) throw new WakeupException();
                client.send(command);
            }
        } catch (WakeupException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Snapshot processing failed for hub " + snapshot.getHubId(), exception);
        }
    }
}
