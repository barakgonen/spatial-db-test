package com.aistracker.memoryservice.web;

import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.web.AbstractTrackController;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemoryTrackController extends AbstractTrackController {

    private final TrackQueryService queryService;

    public MemoryTrackController(TrackQueryService queryService) {
        this.queryService = queryService;
    }

    @Override
    protected TrackQueryService queryService() {
        return queryService;
    }
}
