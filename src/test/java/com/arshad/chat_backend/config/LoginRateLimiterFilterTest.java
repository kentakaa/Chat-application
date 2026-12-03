package com.arshad.chat_backend.config;

import com.arshad.chat_backend.service.RateLimitingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class LoginRateLimiterFilterTest {

    @Mock
    private RateLimitingService rateLimitingService;

    private LoginRateLimiterFilter filter;

    @BeforeEach
    void setUp() {
        filter = new LoginRateLimiterFilter(rateLimitingService);
    }

    @Test
    void loginPost_allowed_passesThroughAndNormalizesUsername() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login");
        req.addParameter("username", "  Alice  ");
        req.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        when(rateLimitingService.tryConsume(anyString(), anyString())).thenReturn(true);

        filter.doFilter(req, res, chain);

        assertThat(res.getRedirectedUrl()).isNull();
        assertThat(chain.getRequest()).isNotNull();
        verify(rateLimitingService).tryConsume("auth:login-ip", "1.2.3.4");
        verify(rateLimitingService).tryConsume("auth:login", "alice");
    }

    @Test
    void loginPost_userBucketExhausted_redirectsToError() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login");
        req.addParameter("username", "alice");
        req.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        when(rateLimitingService.tryConsume("auth:login-ip", "1.2.3.4")).thenReturn(true);
        when(rateLimitingService.tryConsume("auth:login", "alice")).thenReturn(false);

        filter.doFilter(req, res, chain);

        assertThat(res.getRedirectedUrl()).isEqualTo("/login?error");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void loginPost_ipBucketExhausted_redirectsAndSkipsUserBucket() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/login");
        req.addParameter("username", "alice");
        req.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        when(rateLimitingService.tryConsume("auth:login-ip", "1.2.3.4")).thenReturn(false);

        filter.doFilter(req, res, chain);

        assertThat(res.getRedirectedUrl()).isEqualTo("/login?error");
        assertThat(chain.getRequest()).isNull();
        verify(rateLimitingService, never()).tryConsume(eq("auth:login"), anyString());
    }

    @Test
    void nonLoginRequest_skipped_completely() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/login");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        verifyNoInteractions(rateLimitingService);
        assertThat(chain.getRequest()).isNotNull();
    }
}
