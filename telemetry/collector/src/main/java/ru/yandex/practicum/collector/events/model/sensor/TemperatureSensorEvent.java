package ru.yandex.practicum.collector.events.model.sensor;

import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import ru.yandex.practicum.grpc.telemetry.event.ClimateSensorProto;

import java.time.Instant;

@Getter
@Setter
public class TemperatureSensorEvent extends SensorEvent {
    @NotNull
    private final int temperatureC;
    @NotNull
    private final int temperatureF;

    @Builder
    public TemperatureSensorEvent(
            String id,
            String hubId,
            Instant timestamp,
            int temperatureC,
            int temperatureF
    ) {
        super(id, hubId, timestamp);
        this.temperatureC = temperatureC;
        this.temperatureF = temperatureF;
    }


    @Override
    public SensorEventType getType() {
        return SensorEventType.TEMPERATURE_SENSOR_EVENT;
    }
}
