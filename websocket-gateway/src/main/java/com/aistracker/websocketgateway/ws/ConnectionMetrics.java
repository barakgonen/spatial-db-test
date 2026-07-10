package com.aistracker.websocketgateway.ws;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.concurrent.atomic.AtomicInteger;

@Component
public class ConnectionMetrics {

    private final AtomicInteger connectedClients = new AtomicInteger(0);

    public ConnectionMetrics(MeterRegistry meterRegistry) {
        meterRegistry.gauge("websocket.clients.connected", connectedClients);
    }

    @EventListener
    public void onConnect(SessionConnectedEvent event) {
        connectedClients.incrementAndGet();
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        connectedClients.decrementAndGet();
    }
}
