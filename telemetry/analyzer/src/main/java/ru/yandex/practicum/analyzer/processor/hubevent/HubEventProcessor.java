package ru.yandex.practicum.analyzer.processor.hubevent;

import org.apache.kafka.clients.consumer.Consumer;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.analyzer.config.AnalyzerKafkaProperties;
import ru.yandex.practicum.analyzer.processor.KafkaProcessor;
import ru.yandex.practicum.analyzer.service.HubEventService;
import ru.yandex.practicum.kafka.telemetry.event.HubEventAvro;

@Component
public class HubEventProcessor extends KafkaProcessor<HubEventAvro> {
    private final HubEventService service;

    public HubEventProcessor(Consumer<String, HubEventAvro> consumer, AnalyzerKafkaProperties settings,
                             HubEventService service) {
        super(consumer, settings.hubEvents());
        this.service = service;
    }

    @Override
    protected void process(HubEventAvro event) {
        try {
            service.handle(event);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Hub event processing failed for hub " + event.getHubId(), exception);
        }
    }
}
