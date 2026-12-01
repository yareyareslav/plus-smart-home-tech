package ru.yandex.practicum.collector.events.service;

import com.google.protobuf.Timestamp;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.grpc.telemetry.collector.CollectorControllerGrpc;
import ru.yandex.practicum.grpc.telemetry.event.SensorEventProto;
import ru.yandex.practicum.grpc.telemetry.event.TemperatureSensorProto;

import java.time.Instant;

@Component
public class EventDataProducer {
    private static final Logger log = LoggerFactory.getLogger(EventDataProducer.class);

    @GrpcClient("collector")
    private CollectorControllerGrpc.CollectorControllerBlockingStub collectorStub;

    private int getRandomSensorValue(int prev) {
        final int DELTA = 3;
        int rand = (int) Math.floor(Math.random() * DELTA) + prev;
        return Math.clamp(rand, -50, 100);
    }

    private SensorEventProto createTemperatureSensorEvent(SensorEventProto sensor) {
        int temperatureCelsius = getRandomSensorValue(
                sensor
                        .getTemperatureSensor()
                        .getTemperatureC()
        );
        int temperatureFahrenheit = (int) (temperatureCelsius * 1.8 + 32);
        Instant ts = Instant.now();


        return SensorEventProto.newBuilder()
                .setId(sensor.getId())
                .setTimestamp(Timestamp.newBuilder()
                        .setSeconds(ts.getEpochSecond())
                        .setNanos(ts.getNano())
                ).setTemperatureSensor(
                        TemperatureSensorProto.newBuilder()
                                .setTemperatureC(temperatureCelsius)
                                .setTemperatureF(temperatureFahrenheit)
                                .build()
                )
                .build();
    }

    private void sendElement(SensorEventProto event) {
        log.info("Sending data: {}", event.getAllFields());
        com.google.protobuf.Empty response = collectorStub.collectSensorEvent(event);
        log.info("Received response from collector: {}", response);
    }
}
