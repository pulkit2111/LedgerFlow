package io.ledgerflow.monitoring;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@Profile("monitoring")
public class MonitoringSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain ledgerFlowMonitoring(HttpSecurity http) throws Exception {
        // The existing application chain handles every other request.
        return http.securityMatcher(request ->
                    request.getLocalPort() == 9091 && "GET".equals(request.getMethod())
                    && ("/actuator/health".equals(request.getRequestURI())
                        || "/actuator/prometheus".equals(request.getRequestURI())))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }
}
