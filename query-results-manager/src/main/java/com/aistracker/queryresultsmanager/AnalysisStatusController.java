package com.aistracker.queryresultsmanager;

import com.aistracker.common.sector.SectorQueryAnalysis;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/analysis")
public class AnalysisStatusController {

    private final QueryResultCorrelator correlator;

    public AnalysisStatusController(QueryResultCorrelator correlator) {
        this.correlator = correlator;
    }

    @GetMapping("/status")
    public SectorQueryAnalysis status() {
        return correlator.lastAnalysis();
    }
}
