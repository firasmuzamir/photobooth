package com.photobooth.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP-over-WebSocket so the Kiosk screen learns about a finished photo the
 * instant it exists, instead of polling for it.
 *
 * Only the server ever publishes here — the Kiosk is a pure subscriber. That is
 * why there is no @MessageMapping anywhere: clients never send STOMP messages,
 * they just listen on /topic/photos. Guest actions go over plain REST instead.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // In-memory broker is plenty: one kiosk, a handful of phones, no
        // persistence or delivery guarantees needed. No external broker.
        registry.enableSimpleBroker("/topic");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Registered twice on purpose.
        //
        // The plain endpoint lets the browser use its native WebSocket, which
        // keeps the frontend free of the sockjs-client dependency and the
        // `global is not defined` polyfill dance it requires under Vite.
        //
        // The SockJS variant (served from /ws/**) stays as a fallback for any
        // phone or captive-portal Wi-Fi that blocks raw WebSocket upgrades.
        //
        // Origins are wildcarded because in development the Kiosk is served by
        // Vite on :5173 while the API is on :8080. This is an offline LAN with
        // no auth and no cookies, so a wildcard costs us nothing.
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*");
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }
}
