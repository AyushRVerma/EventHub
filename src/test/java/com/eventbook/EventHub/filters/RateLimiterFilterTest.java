package com.eventbook.EventHub.filters;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class RateLimiterFilterTest {

    private static final String PURCHASE_PATH =
            "/api/v1/events/event-id/ticket-types/type-id/tickets";

    private RedisTemplate<String, String> redisTemplate;
    private RateLimiterFilter filter;
    private final Map<String, Integer> requestsByBucket = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        filter = new RateLimiterFilter(redisTemplate);
        doAnswer(invocation -> {
            List<String> keys = invocation.getArgument(1);
            int requests = requestsByBucket.merge(keys.getFirst(), 1, Integer::sum);
            return requests <= 5 ? 1L : 0L;
        }).when(redisTemplate).execute(any(RedisScript.class), anyList(), any(), any(), any());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void sixthPurchaseIsLimitedButAnotherUserHasAnIndependentBucket()
            throws ServletException, IOException {
        authenticate("first-user");
        for (int i = 0; i < 5; i++) {
            MockHttpServletResponse response = purchase();
            assertEquals(200, response.getStatus());
        }

        MockHttpServletResponse limited = purchase();
        assertEquals(429, limited.getStatus());
        assertEquals("12", limited.getHeader("Retry-After"));

        authenticate("second-user");
        assertEquals(200, purchase().getStatus());
        assertEquals(6, requestsByBucket.get("token_bucket:first-user"));
        assertEquals(1, requestsByBucket.get("token_bucket:second-user"));
        assertNull(requestsByBucket.get("token_bucket:anonymous"));
    }

    @Test
    void unauthenticatedPurchaseDoesNotConsumeSharedAnonymousBucket()
            throws ServletException, IOException {
        MockHttpServletResponse response = purchase();

        assertEquals(200, response.getStatus());
        verifyNoInteractions(redisTemplate);
    }

    private void authenticate(String subject) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private MockHttpServletResponse purchase() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", PURCHASE_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);
        if (response.getStatus() == 200) {
            assertNotNull(chain.getRequest());
        } else {
            assertNull(chain.getRequest());
        }
        return response;
    }
}
