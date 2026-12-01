package com.codebase.assistant.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Runs after {@link ApiKeyFilter}, so only known clients are counted and the maps stay small.
 * <ul>
 *   <li>requests per minute, per client (all endpoints)</li>
 *   <li>questions per minute, per client ({@code POST /repos/{id}/ask})</li>
 *   <li>questions per day, all clients together (caps the Claude bill)</li>
 *   <li>index runs per day, all clients together ({@code POST /repos}, heavy on CPU)</li>
 * </ul>
 * Day windows follow UTC midnight.
 */
@Component
@Order(3)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Pattern ASK_PATH = Pattern.compile("^/repos/[^/]+/ask$");
    private static final String GLOBAL = "global";

    private final FixedWindowCounter requestsPerClient;
    private final FixedWindowCounter asksPerClient;
    private final FixedWindowCounter asksPerDay;
    private final FixedWindowCounter indexRunsPerDay;

    @Autowired
    public RateLimitFilter(@Value("${app.rate-limit.requests-per-minute:60}") int requestsPerMinute,
                           @Value("${app.rate-limit.asks-per-minute:10}") int asksPerMinute,
                           @Value("${app.rate-limit.asks-per-day:200}") int asksPerDay,
                           @Value("${app.rate-limit.index-runs-per-day:20}") int indexRunsPerDay) {
        this(requestsPerMinute, asksPerMinute, asksPerDay, indexRunsPerDay, Clock.systemUTC());
    }

    RateLimitFilter(int requestsPerMinute, int asksPerMinute, int asksPerDay, int indexRunsPerDay,
                    Clock clock) {
        Duration minute = Duration.ofMinutes(1);
        Duration day = Duration.ofDays(1);
        this.requestsPerClient = new FixedWindowCounter(requestsPerMinute, minute, clock);
        this.asksPerClient = new FixedWindowCounter(asksPerMinute, minute, clock);
        this.asksPerDay = new FixedWindowCounter(asksPerDay, day, clock);
        this.indexRunsPerDay = new FixedWindowCounter(indexRunsPerDay, day, clock);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.OPTIONS.matches(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Object attribute = request.getAttribute(ApiKeyFilter.CLIENT_ATTRIBUTE);
        String client = attribute instanceof String id ? id : "unknown";
        boolean isPost = HttpMethod.POST.matches(request.getMethod());
        String path = request.getRequestURI();

        if (!requestsPerClient.tryAcquire(client)) {
            reject(response, requestsPerClient, "Too many requests, slow down");
            return;
        }
        if (isPost && ASK_PATH.matcher(path).matches()) {
            if (!asksPerClient.tryAcquire(client)) {
                reject(response, asksPerClient, "Too many questions, wait a minute");
                return;
            }
            if (!asksPerDay.tryAcquire(GLOBAL)) {
                reject(response, asksPerDay, "Daily question limit reached");
                return;
            }
        }
        if (isPost && "/repos".equals(path) && !indexRunsPerDay.tryAcquire(GLOBAL)) {
            reject(response, indexRunsPerDay, "Daily indexing limit reached");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static void reject(HttpServletResponse response, FixedWindowCounter counter, String message)
            throws IOException {
        response.setHeader("Retry-After", String.valueOf(counter.secondsUntilReset()));
        ErrorResponses.write(response, 429, message);
    }
}
