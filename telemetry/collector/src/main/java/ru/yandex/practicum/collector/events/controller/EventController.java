package ru.yandex.practicum.collector.events.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.yandex.practicum.collector.events.model.device.HubEvent;
import ru.yandex.practicum.collector.events.model.sensor.SensorEvent;
import ru.yandex.practicum.collector.events.service.EventsService;

@RestController
@RequestMapping("/events")
public class EventController {
    private final EventsService eventsService;

    public EventController(EventsService eventsService) {
        this.eventsService = eventsService;
    }

    @PostMapping("/sensors")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void collectSensorsEvents(@Valid @RequestBody SensorEvent event) {
        eventsService.collectSensorsEvents(event);
    }

    @PostMapping("/hubs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void collectHubsEvents(@Valid @RequestBody HubEvent event) {
        eventsService.collectHubsEvents(event);
    }

}
