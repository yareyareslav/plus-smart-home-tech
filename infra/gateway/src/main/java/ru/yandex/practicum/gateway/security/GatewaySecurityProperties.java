package ru.yandex.practicum.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties("app.security")
public record GatewaySecurityProperties(List<TrainingUser> users) {
    public record TrainingUser(String username, String password, List<String> roles) {
    }
}
