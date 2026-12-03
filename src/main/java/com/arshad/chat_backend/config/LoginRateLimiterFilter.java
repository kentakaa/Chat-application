package com.arshad.chat_backend.config;

import com.arshad.chat_backend.service.RateLimitingService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
public class LoginRateLimiterFilter extends OncePerRequestFilter {
    private final RateLimitingService rateLimitingService;
    
    public LoginRateLimiterFilter(RateLimitingService rateLimitingService){
        this.rateLimitingService = rateLimitingService;
    }

    @Override 
    protected boolean shouldNotFilter(HttpServletRequest request){
        return !"POST".equalsIgnoreCase(request.getMethod()) || !"/login".equalsIgnoreCase(request.getRequestURI());
    }
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
                throws ServletException, IOException{
                    String username = request.getParameter("username");
                    String ip = request.getRemoteAddr();

                    boolean ipAllowed = rateLimitingService.tryConsume("auth:login-ip", ip);
                    if (!ipAllowed) {
                        response.sendRedirect("/login?error");
                        return;
                    }
                    // case normalisation 
                    String usernameKey = (username == null || username.isBlank())
                            ? null
                            : username.trim().toLowerCase();

                    boolean userAllowed = usernameKey == null
                            || rateLimitingService.tryConsume("auth:login", usernameKey);
                    if (!userAllowed) {
                        response.sendRedirect("/login?error");
                        return;
                    }

                    filterChain.doFilter(request, response);
                }
}
