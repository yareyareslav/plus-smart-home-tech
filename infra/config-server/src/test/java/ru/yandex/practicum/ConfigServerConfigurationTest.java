package ru.yandex.practicum;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
class ConfigServerConfigurationTest {
    @Autowired private TestRestTemplate http;

    @Test
    void servesGatewayRoutesCorsRetryAndDiscoveryConfiguration() {
        JsonNode environment = http.getForObject("/gateway/default", JsonNode.class);
        assertThat(property(environment, "spring.cloud.gateway.routes[0].uri")).isEqualTo("lb://order-service");
        assertThat(property(environment, "spring.cloud.gateway.routes[1].uri")).isEqualTo("lb://product-service");
        assertThat(property(environment, "spring.cloud.gateway.routes[2].uri")).isEqualTo("lb://inventory-service");
        assertThat(property(environment, "spring.cloud.gateway.default-filters[0].args.methods")).isEqualTo("GET");
        assertThat(property(environment, "spring.cloud.gateway.globalcors.add-to-simple-url-handler-mapping"))
                .isEqualTo("true");
        assertThat(property(environment, "eureka.client.serviceUrl.defaultZone")).contains("8761/eureka/");
    }

    @Test
    void servesFeignAndCircuitBreakerSettingsForOrderService() {
        JsonNode environment = http.getForObject("/order-service/default", JsonNode.class);
        assertThat(property(environment, "spring.cloud.openfeign.circuitbreaker.enabled")).isEqualTo("true");
        assertThat(property(environment, "spring.cloud.openfeign.client.config.default.readTimeout"))
                .isEqualTo("2000");
        assertThat(property(environment, "resilience4j.circuitbreaker.instances.product-service.baseConfig"))
                .isEqualTo("default");
        assertThat(property(environment, "resilience4j.circuitbreaker.instances.inventory-service.baseConfig"))
                .isEqualTo("default");
    }

    private String property(JsonNode environment, String name) {
        for (JsonNode source : environment.path("propertySources")) {
            JsonNode value = source.path("source").get(name);
            if (value != null) {
                return value.asText();
            }
        }
        throw new AssertionError("Missing configuration property: " + name);
    }
}
