package ru.yandex.practicum.analyzer.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.Map;

@Validated
@ConfigurationProperties("analyzer.kafka")
public record AnalyzerKafkaProperties(@NotBlank String bootstrapServers,
                                      @NotNull @Valid ConsumerSettings hubEvents,
                                      @NotNull @Valid ConsumerSettings snapshots) {
    public record ConsumerSettings(@NotBlank String topic, @NotNull Duration pollTimeout,
                                   @NotNull Map<String, String> properties) {
        public ConsumerSettings {
            if (pollTimeout != null && (pollTimeout.isZero() || pollTimeout.isNegative())) {
                throw new IllegalArgumentException("poll-timeout must be positive");
            }
        }
    }
}
