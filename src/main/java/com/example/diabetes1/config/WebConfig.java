package com.example.diabetes1.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final ApiKeyInterceptor apiKeyInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // only apply the API key check to actual API routes
        // static files (HTML/CSS/JS) must be excluded or the browser
        // can never even load the frontend page
        registry.addInterceptor(apiKeyInterceptor)
                .addPathPatterns(
                        "/users/**",
                        "/glucose-readings/**",
                        "/insulin-doses/**",
                        "/meals/**",
                        "/suggestions/**",
                        "/ai-suggest/**",
                        "/night-log/**",
                        "/daily-status/**"
                );
        // /app (health check) and all static assets are intentionally unprotected
    }
}
