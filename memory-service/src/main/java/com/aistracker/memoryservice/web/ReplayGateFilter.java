package com.aistracker.memoryservice.web;

import com.aistracker.memoryservice.replay.ReplayState;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** Returns 503 for /tracks/** until the Kafka replay has finished rebuilding in-memory state. */
@Component
public class ReplayGateFilter extends HttpFilter {

    private final ReplayState replayState;

    public ReplayGateFilter(ReplayState replayState) {
        this.replayState = replayState;
    }

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        if (req.getRequestURI().startsWith("/tracks") && !replayState.isReady()) {
            res.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            res.setContentType("application/json");
            res.getWriter().write("{\"status\":\"REPLAYING\",\"message\":\"cache is rebuilding from Kafka replay\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
