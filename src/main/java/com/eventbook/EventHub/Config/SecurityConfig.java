package com.eventbook.EventHub.Config;

import com.eventbook.EventHub.filters.RateLimiterFilter;
import com.eventbook.EventHub.filters.UserProvisioningFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.Arrays;


@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public FilterRegistrationBean<RateLimiterFilter> rateLimiterFilterRegistration(
            RateLimiterFilter rateLimiterFilter) {
        FilterRegistrationBean<RateLimiterFilter> registration = new FilterRegistrationBean<>(rateLimiterFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            UserProvisioningFilter userProvisioningFilter,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            RateLimiterFilter rateLimiterFilter) throws Exception {

        http
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(
                        authorize ->
                                //Catch all rule
                                authorize
                                        .requestMatchers("/swagger-ui/**" , "/v3/api-docs/**").permitAll()  //documentation
                                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                                        .requestMatchers("/api/v1/webhooks/razorpay").permitAll()  // payments
                                        .requestMatchers("/api/v1/auth/register", "/api/v1/config/**").permitAll() // register

                                        .requestMatchers(HttpMethod.GET, "/api/v1/published-events", "/api/v1/published-events/**").permitAll()
                                        .requestMatchers(HttpMethod.GET, "/api/v1/events/*/photos", "/api/v1/events/photos/*").permitAll()
                                        .requestMatchers("/api/v1/events").hasRole("ORGANIZER")
                                        .requestMatchers(HttpMethod.GET, "/api/v1/events/*").hasRole("ORGANIZER")
                                        .requestMatchers(HttpMethod.PUT, "/api/v1/events/*").hasRole("ORGANIZER")
                                        .requestMatchers(HttpMethod.DELETE, "/api/v1/events/*").hasRole("ORGANIZER")
                                        .requestMatchers("/api/v1/organizer/**").hasAnyRole("ORGANIZER", "ADMIN")
                                        .requestMatchers("/api/v1/ticket-validations/**")
                                        .hasAnyRole("STAFF", "ORGANIZER", "ADMIN")
                                        .requestMatchers("/api/v1/events/*/waiting-room/**").hasRole("ATTENDEE")
                                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/verify").hasRole("ATTENDEE")
                                        .requestMatchers(HttpMethod.POST, "/api/v1/events/*/ticket-types/*/tickets").hasRole("ATTENDEE")
                                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.disable())    // Stateless
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(
//                                Customizer.withDefaults()
                                jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)
                        ))
                .addFilterAfter(userProvisioningFilter, BearerTokenAuthenticationFilter.class)
                .addFilterAfter(rateLimiterFilter,UserProvisioningFilter.class);

        return http.build();

    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Location"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }


}
