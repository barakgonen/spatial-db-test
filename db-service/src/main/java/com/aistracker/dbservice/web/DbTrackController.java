package com.aistracker.dbservice.web;

import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.web.AbstractTrackController;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DbTrackController extends AbstractTrackController {

    private final TrackQueryService queryService;

    public DbTrackController(TrackQueryService queryService) {
        this.queryService = queryService;
    }

    @Override
    protected TrackQueryService queryService() {
        return queryService;
    }
}
