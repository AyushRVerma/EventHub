package com.eventbook.EventHub.Config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
public class KeycloakHttpConfig {
    @Bean
    RestTemplate keycloakRestTemplate() {
        return new RestTemplate();
    }
}
