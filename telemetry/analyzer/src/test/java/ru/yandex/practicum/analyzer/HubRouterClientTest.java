package ru.yandex.practicum.analyzer;

import com.google.protobuf.Empty;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.yandex.practicum.analyzer.client.HubRouterClient;
import ru.yandex.practicum.analyzer.domain.DeviceCommand;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ActionDefinition;
import ru.yandex.practicum.grpc.telemetry.event.DeviceActionRequest;
import ru.yandex.practicum.grpc.telemetry.hubrouter.HubRouterControllerGrpc;
import ru.yandex.practicum.kafka.telemetry.event.ActionTypeAvro;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HubRouterClientTest {
    private Server server;
    private ManagedChannel channel;
    private HubRouterClient client;
    private final AtomicReference<DeviceActionRequest> received = new AtomicReference<>();
    private final Instant timestamp = Instant.parse("2026-01-01T00:00:00.123456789Z");

    @BeforeEach
    void startServer() throws Exception {
        server = ServerBuilder.forPort(0).addService(new HubRouterControllerGrpc.HubRouterControllerImplBase() {
            @Override
            public void handleDeviceAction(DeviceActionRequest request, StreamObserver<Empty> response) {
                received.set(request);
                response.onNext(Empty.getDefaultInstance());
                response.onCompleted();
            }
        }).build().start();
        channel = ManagedChannelBuilder.forAddress("localhost", server.getPort()).usePlaintext().build();
        client = new HubRouterClient(HubRouterControllerGrpc.newBlockingStub(channel), Duration.ofSeconds(2));
    }

    @AfterEach
    void close() throws Exception {
        if (channel != null) channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        if (server != null) server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void sendsRoutingFieldsAndPreservesOptionalValueAndTimestamp() {
        client.send(command(ActionTypeAvro.ACTIVATE, null));
        var request = received.get();
        assertThat(request.getHubId()).isEqualTo("hub");
        assertThat(request.getScenarioName()).isEqualTo("scenario");
        assertThat(request.getAction().getSensorId()).isEqualTo("device");
        assertThat(request.getAction().getType().name()).isEqualTo("ACTIVATE");
        assertThat(request.getAction().hasValue()).isFalse();
        assertThat(request.getTimestamp().getSeconds()).isEqualTo(timestamp.getEpochSecond());
        assertThat(request.getTimestamp().getNanos()).isEqualTo(timestamp.getNano());
        client.send(command(ActionTypeAvro.SET_VALUE, 0));
        assertThat(received.get().getAction().hasValue()).isTrue();
        assertThat(received.get().getAction().getValue()).isZero();
    }

    @Test
    void propagatesFailedRpc() throws Exception {
        server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        assertThatThrownBy(() -> client.send(command(ActionTypeAvro.INVERSE, null)))
                .isInstanceOf(io.grpc.StatusRuntimeException.class);
    }

    private DeviceCommand command(ActionTypeAvro type, Integer value) {
        return new DeviceCommand("hub", "scenario", new ActionDefinition("device", type, value), timestamp);
    }
}
