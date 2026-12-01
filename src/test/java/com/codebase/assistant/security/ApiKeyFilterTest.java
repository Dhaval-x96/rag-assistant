package com.codebase.assistant.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyFilterTest {

    private final ApiKeyFilter filter = new ApiKeyFilter(" key-one , key-two ");

    private MockHttpServletResponse run(ApiKeyFilter filter, MockHttpServletRequest request, MockFilterChain chain)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    @Test
    void rejectsEverythingWhenNoKeysConfigured() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/repos");
        request.addHeader(ApiKeyFilter.HEADER, "anything");
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(new ApiKeyFilter(""), request, chain);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void rejectsMissingKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(filter, new MockHttpServletRequest("GET", "/repos"), chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("Missing or invalid API key");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void rejectsWrongKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/repos");
        request.addHeader(ApiKeyFilter.HEADER, "key-three");
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(filter, request, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void acceptsValidKeyAndTagsClient() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/repos");
        request.addHeader(ApiKeyFilter.HEADER, "key-two");
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(filter, request, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
        assertThat(request.getAttribute(ApiKeyFilter.CLIENT_ATTRIBUTE)).isEqualTo("client-1");
    }

    @Test
    void letsPreflightThroughWithoutKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run(filter, new MockHttpServletRequest("OPTIONS", "/repos"), chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }
}
