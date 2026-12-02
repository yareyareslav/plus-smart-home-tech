package ru.yandex.practicum.analyzer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.apache.kafka.clients.consumer.Consumer;
import ru.yandex.practicum.analyzer.processor.AnalyzerRuntime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.yandex.practicum.analyzer.service.HubEventService;
import ru.yandex.practicum.analyzer.service.ScenarioService;
import ru.yandex.practicum.kafka.telemetry.event.*;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class HubEventPersistenceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16.1");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockBean private AnalyzerRuntime runtime;
    @MockBean(name = "hubEventConsumer") private Consumer<String, HubEventAvro> hubConsumer;
    @MockBean(name = "snapshotConsumer") private Consumer<String, SensorsSnapshotAvro> snapshotConsumer;

    @Autowired private HubEventService events;
    @Autowired private ScenarioService scenarios;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        jdbc.execute("TRUNCATE scenario_conditions, scenario_actions, conditions, actions, scenarios, sensors RESTART IDENTITY");
        send("hub", new DeviceAddedEventAvro("sensor", DeviceTypeAvro.TEMPERATURE_SENSOR));
        send("hub", new DeviceAddedEventAvro("heater", DeviceTypeAvro.SWITCH_SENSOR));
    }

    @Test
    void persistsAndReplacesScenarioWithoutOrphans() {
        send("hub", scenario(15));
        send("hub", scenario(20));
        send("hub", new DeviceAddedEventAvro("sensor", DeviceTypeAvro.TEMPERATURE_SENSOR));
        var stored = scenarios.findByHubId("hub");
        assertThat(stored).singleElement().satisfies(s -> {
            assertThat(s.conditions()).singleElement().satisfies(c -> assertThat(c.value()).isEqualTo(20));
            assertThat(s.actions()).singleElement().satisfies(a -> assertThat(a.value()).isNull());
        });
        assertThat(count("sensors")).isEqualTo(2);
        assertThat(count("scenarios")).isEqualTo(1);
        assertThat(count("conditions")).isEqualTo(1);
        assertThat(count("actions")).isEqualTo(1);
        assertThat(scenarios.findByHubId("other")).isEmpty();
    }

    @Test
    void rejectsAnyForeignDeviceAndKeepsExistingScenario() {
        send("hub", scenario(15));
        send("other", new DeviceAddedEventAvro("foreign", DeviceTypeAvro.SWITCH_SENSOR));
        var invalid = scenario(25);
        invalid.setActions(List.of(new DeviceActionAvro("heater", ActionTypeAvro.ACTIVATE, null),
                new DeviceActionAvro("foreign", ActionTypeAvro.DEACTIVATE, null)));
        assertThatThrownBy(() -> send("hub", invalid)).isInstanceOf(IllegalArgumentException.class);
        assertThat(scenarios.findByHubId("hub").getFirst().conditions().getFirst().value()).isEqualTo(15);
        assertThatThrownBy(() -> send("other", new DeviceAddedEventAvro("sensor", DeviceTypeAvro.SWITCH_SENSOR)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deletingDeviceRemovesEntireDependentScenarioAndAllowsRepeatedDeletes() {
        send("hub", scenario(15));
        send("hub", new DeviceRemovedEventAvro("sensor"));
        send("hub", new DeviceRemovedEventAvro("sensor"));
        send("hub", new ScenarioRemovedEventAvro("warm"));
        assertThat(scenarios.findByHubId("hub")).isEmpty();
        assertThat(count("conditions")).isZero();
        assertThat(count("actions")).isZero();
        assertThat(count("scenario_conditions")).isZero();
        assertThat(count("scenario_actions")).isZero();
        assertThat(count("sensors")).isEqualTo(1);
    }

    @Test
    void removesScenarioAndNormalizesBooleanValue() {
        send("hub", new ScenarioAddedEventAvro("switch", List.of(new ScenarioConditionAvro("heater",
                ConditionTypeAvro.SWITCH, ConditionOperationAvro.EQUALS, true)),
                List.of(new DeviceActionAvro("heater", ActionTypeAvro.SET_VALUE, 0))));
        assertThat(scenarios.findByHubId("hub").getFirst().conditions().getFirst().value()).isEqualTo(1);
        send("hub", new ScenarioRemovedEventAvro("switch"));
        send("hub", new ScenarioRemovedEventAvro("switch"));
        assertThat(count("conditions")).isZero();
        assertThat(count("actions")).isZero();
    }

    @Test
    void databaseTriggerRejectsCrossHubAssociation() {
        send("hub", scenario(15));
        send("other", new DeviceAddedEventAvro("foreign", DeviceTypeAvro.SWITCH_SENSOR));
        assertThatThrownBy(() -> jdbc.update("INSERT INTO scenario_actions "
                + "SELECT id, 'foreign', (SELECT id FROM actions LIMIT 1) FROM scenarios LIMIT 1"))
                .hasMessageContaining("Hub IDs do not match");
    }

    private ScenarioAddedEventAvro scenario(int value) {
        return new ScenarioAddedEventAvro("warm", List.of(new ScenarioConditionAvro("sensor",
                ConditionTypeAvro.TEMPERATURE, ConditionOperationAvro.LOWER_THAN, value)),
                List.of(new DeviceActionAvro("heater", ActionTypeAvro.ACTIVATE, null)));
    }

    private void send(String hub, Object payload) {
        events.handle(new HubEventAvro(hub, Instant.now(), payload));
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}

