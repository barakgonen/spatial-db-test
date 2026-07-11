package com.aistracker.websocketgateway.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * Broadcasts to /topic/tracks/db and /topic/tracks/memory. Viewport
 * filtering (spec: "filter updates by viewport") is done client-side in
 * the UI against the full broadcast stream rather than per-session
 * server-side STOMP user destinations - simpler and sufficient at the
 * vessel counts this benchmark targets; a documented v1 simplification.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns("*").withSockJS();
        registry.addEndpoint("/ws").setAllowedOriginPatterns("*");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    /**
     * Spring's default send-buffer-size-limit is 512KB - a large benchmark run (hundreds of
     * vessels at several updates/sec/vessel, across two /topic/tracks/* streams) can burst past
     * that in well under a second if the browser's JS event loop can't drain fast enough, causing
     * Spring to forcibly terminate the session ("Buffer size ... exceeds the allowed limit
     * 524288"). Raised well above the largest realistic burst so a slow client degrades instead
     * of getting disconnected outright.
     */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setSendBufferSizeLimit(8 * 1024 * 1024);
        registration.setSendTimeLimit(20_000);
    }
}
