package com.codebase.assistant.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    /** A clock the test can move forward. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final String ASK = "/repos/3f2a7c1e-0000-0000-0000-000000000000/ask";

    // 10 seconds into a minute, so "next minute" is 50 seconds away.
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:10Z"));

    private static MockHttpServletRequest request(String method, String path, String client) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setAttribute(ApiKeyFilter.CLIENT_ATTRIBUTE, client);
        return request;
    }

    private static MockHttpServletResponse run(RateLimitFilter filter, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void limitsQuestionsPerClientPerMinute() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(100, 2, 100, 100, clock);

        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
        MockHttpServletResponse third = run(filter, request("POST", ASK, "client-0"));

        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(third.getHeader("Retry-After")).isEqualTo("50");
        // Another client has its own per-minute budget.
        assertThat(run(filter, request("POST", ASK, "client-1")).getStatus()).isEqualTo(200);
    }

    @Test
    void minuteWindowResets() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(100, 1, 100, 100, clock);

        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(429);

        clock.advance(Duration.ofSeconds(50));

        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
    }

    @Test
    void dailyQuestionCapIsSharedByAllClients() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(100, 100, 2, 100, clock);

        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("POST", ASK, "client-1")).getStatus()).isEqualTo(200);
        MockHttpServletResponse third = run(filter, request("POST", ASK, "client-2"));

        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(third.getContentAsString()).contains("Daily question limit reached");
    }

    @Test
    void limitsIndexRunsPerDay() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(100, 100, 100, 1, clock);

        assertThat(run(filter, request("POST", "/repos", "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("POST", "/repos", "client-0")).getStatus()).isEqualTo(429);
        // Reading repos is not an index run.
        assertThat(run(filter, request("GET", "/repos", "client-0")).getStatus()).isEqualTo(200);
    }

    @Test
    void limitsAllRequestsPerClientPerMinute() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(2, 100, 100, 100, clock);

        assertThat(run(filter, request("GET", "/repos", "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("GET", "/repos", "client-0")).getStatus()).isEqualTo(200);
        assertThat(run(filter, request("GET", "/repos", "client-0")).getStatus()).isEqualTo(429);
    }

    @Test
    void readsDoNotUseQuestionBudget() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(100, 1, 1, 100, clock);

        run(filter, request("GET", "/repos", "client-0"));
        run(filter, request("GET", "/repos/3f2a7c1e-0000-0000-0000-000000000000", "client-0"));

        assertThat(run(filter, request("POST", ASK, "client-0")).getStatus()).isEqualTo(200);
    }
}
