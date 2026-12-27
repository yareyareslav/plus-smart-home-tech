package ru.yandex.practicum.gateway.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.config.GlobalCorsProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.OPTIONS;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

@Configuration(proxyBeanMethods = false)
@EnableWebFluxSecurity
@EnableConfigurationProperties(GatewaySecurityProperties.class)
public class GatewaySecurityConfig {
    private static final String[] CATALOG_PATHS = {
            "/api/products/**", "/api/categories/**", "/api/inventory/**"
    };

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, GlobalCorsProperties gatewayCors) {
        var corsSource = new UrlBasedCorsConfigurationSource();
        gatewayCors.getCorsConfigurations().forEach(corsSource::registerCorsConfiguration);

        return http
                .cors(cors -> cors.configurationSource(corsSource))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .httpBasic(Customizer.withDefaults())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(OPTIONS, "/**").permitAll()
                        .pathMatchers(GET, CATALOG_PATHS).permitAll()
                        .pathMatchers(GET, "/api/orders").hasRole("ADMIN")
                        .pathMatchers(GET, "/api/orders/by-email", "/api/orders/{id}").hasRole("USER")
                        .pathMatchers(POST, "/api/orders/**").hasRole("USER")
                        .pathMatchers(POST, CATALOG_PATHS).hasRole("ADMIN")
                        .pathMatchers(PUT, CATALOG_PATHS).hasRole("ADMIN")
                        .pathMatchers(PATCH, CATALOG_PATHS).hasRole("ADMIN")
                        .pathMatchers(DELETE, CATALOG_PATHS).hasRole("ADMIN")
                        .anyExchange().denyAll())
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    MapReactiveUserDetailsService users(GatewaySecurityProperties properties, PasswordEncoder passwordEncoder) {
        var users = properties.users().stream()
                .map(user -> User.withUsername(user.username())
                        .password(passwordEncoder.encode(user.password()))
                        .roles(user.roles().toArray(String[]::new))
                        .build())
                .toList();
        return new MapReactiveUserDetailsService(users);
    }
}
