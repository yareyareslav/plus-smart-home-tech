package ru.yandex.practicum.analyzer.client;

import com.google.protobuf.Timestamp;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.yandex.practicum.analyzer.domain.DeviceCommand;
import ru.yandex.practicum.grpc.telemetry.event.ActionTypeProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceActionProto;
import ru.yandex.practicum.grpc.telemetry.event.DeviceActionRequest;
import ru.yandex.practicum.grpc.telemetry.hubrouter.HubRouterControllerGrpc.HubRouterControllerBlockingStub;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Service
public class HubRouterClient {
    private final HubRouterControllerBlockingStub client;
    private final Duration deadline;

    public HubRouterClient(@GrpcClient("hub-router") HubRouterControllerBlockingStub client,
                           @Value("${analyzer.rpc-deadline:5s}") Duration deadline) {
        if (deadline.isNegative() || deadline.isZero()) {
            throw new IllegalArgumentException("RPC deadline must be positive");
        }
        this.client = client;
        this.deadline = deadline;
    }

    public void send(DeviceCommand command) {
        var action = DeviceActionProto.newBuilder()
                .setSensorId(command.action().sensorId())
                .setType(ActionTypeProto.valueOf(command.action().type().name()));
        if (command.action().value() != null) {
            action.setValue(command.action().value());
        }
        var request = DeviceActionRequest.newBuilder()
                .setHubId(command.hubId())
                .setScenarioName(command.scenarioName())
                .setAction(action)
                .setTimestamp(Timestamp.newBuilder().setSeconds(command.timestamp().getEpochSecond())
                        .setNanos(command.timestamp().getNano()))
                .build();
        client.withDeadlineAfter(deadline.toNanos(), TimeUnit.NANOSECONDS).handleDeviceAction(request);
    }
}
