package ru.yandex.practicum.collector.events.controller;

import com.google.protobuf.Empty;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import ru.yandex.practicum.collector.events.kafka.producer.EventProducer;
import ru.yandex.practicum.collector.events.mapper.GrpcEventMapper;
import ru.yandex.practicum.grpc.telemetry.collector.CollectorControllerGrpc;
import ru.yandex.practicum.grpc.telemetry.event.HubEventProto;
import ru.yandex.practicum.grpc.telemetry.event.SensorEventProto;

@GrpcService
public class GrpcEventController extends CollectorControllerGrpc.CollectorControllerImplBase {
    private final EventProducer producer;

    public GrpcEventController(EventProducer producer) {
        this.producer = producer;
    }

    @Override
    public void collectSensorEvent(SensorEventProto request, StreamObserver<Empty> responseObserver) {
        collect(() -> producer.sendSensorEvent(GrpcEventMapper.toAvro(request)), responseObserver);
    }

    @Override
    public void collectHubEvent(HubEventProto request, StreamObserver<Empty> responseObserver) {
        collect(() -> producer.sendHubEvent(GrpcEventMapper.toAvro(request)), responseObserver);
    }

    private void collect(Runnable action, StreamObserver<Empty> responseObserver) {
        try {
            action.run();
        } catch (IllegalArgumentException exception) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(exception.getMessage())
                    .withCause(exception).asRuntimeException());
            return;
        } catch (Exception exception) {
            responseObserver.onError(Status.INTERNAL.withDescription("Failed to publish event")
                    .withCause(exception).asRuntimeException());
            return;
        }
        responseObserver.onNext(Empty.getDefaultInstance());
        responseObserver.onCompleted();
    }
}
