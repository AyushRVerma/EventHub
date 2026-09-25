package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.Config.JpaConfiguration;
import com.eventbook.EventHub.Config.SecurityConfig;
import com.eventbook.EventHub.Config.JwtAuthenticationConverter;
import com.eventbook.EventHub.filters.RateLimiterFilter;
import com.eventbook.EventHub.filters.UserProvisioningFilter;
import com.eventbook.EventHub.mappers.TicketMapper;
import com.eventbook.EventHub.services.QrCodeService;
import com.eventbook.EventHub.services.TicketService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        value = TicketController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JpaConfiguration.class))
@Import(SecurityConfig.class)
class TicketControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TicketService ticketService;
    @MockitoBean
    private TicketMapper ticketMapper;
    @MockitoBean
    private QrCodeService qrCodeService;
    @MockitoBean
    private UserProvisioningFilter userProvisioningFilter;
    @MockitoBean
    private RateLimiterFilter rateLimiterFilter;
    @MockitoBean
    private JwtAuthenticationConverter jwtAuthenticationConverter;
    @BeforeEach
    void allowCustomFiltersToContinue() throws Exception {
        doAnswer(invocation -> {
            FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(userProvisioningFilter).doFilter(any(), any(), any());
        doAnswer(invocation -> {
            FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(rateLimiterFilter).doFilter(any(), any(), any());
    }

    @Test
    void manualEmailEndpointIsRemoved() throws Exception {
        mockMvc.perform(post("/api/v1/tickets/send-confirmation-email")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isMethodNotAllowed());
    }
}
