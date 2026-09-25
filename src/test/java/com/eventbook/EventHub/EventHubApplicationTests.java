package com.eventbook.EventHub;

import com.eventbook.EventHub.filters.RateLimiterFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

@SpringBootTest
@ActiveProfiles("test")
class EventHubApplicationTests {

	@Autowired
	private FilterRegistrationBean<RateLimiterFilter> rateLimiterFilterRegistration;

	@Autowired
	private RateLimiterFilter rateLimiterFilter;

	@Autowired
	private FilterChainProxy springSecurityFilterChain;

	@Test
	void contextLoads() {
	}

	@Test
	void rateLimiterRunsOnlyInSecurityChain() {
		assertSame(rateLimiterFilter, rateLimiterFilterRegistration.getFilter());
		assertFalse(rateLimiterFilterRegistration.isEnabled());
		assertEquals(1, springSecurityFilterChain.getFilterChains().stream()
				.flatMap(chain -> chain.getFilters().stream())
				.filter(filter -> filter == rateLimiterFilter)
				.count());
	}

}
