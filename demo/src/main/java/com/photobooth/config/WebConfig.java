package com.photobooth.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web-layer plumbing: CORS during development, and SPA routing in production.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // During development the React app is served by Vite on :5173 while the
        // API is on :8080 — a different origin, so the browser preflights every
        // POST. In production both come from :8080 and this is a no-op.
        //
        // A wildcard is acceptable precisely because this app is offline, has no
        // authentication and no cookies: there is no cross-origin secret to steal.
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders("*");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // The built React bundle is a single index.html handling both views.
        // Without this, a browser opening /kiosk directly would 404, because
        // that route only exists inside the JavaScript router.
        registry.addViewController("/kiosk").setViewName("forward:/index.html");
    }
}
