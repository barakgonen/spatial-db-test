package com.aistracker.queryresultsmanager;

import com.aistracker.common.sector.CameraFovAnalysis;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/analysis")
public class AnalysisStatusController {

    private final CameraFovResultCorrelator cameraFovCorrelator;

    public AnalysisStatusController(CameraFovResultCorrelator cameraFovCorrelator) {
        this.cameraFovCorrelator = cameraFovCorrelator;
    }

    @GetMapping("/camera-fov/status")
    public Map<String, CameraFovAnalysis> cameraFovStatus() {
        return cameraFovCorrelator.lastAnalysisByCamera();
    }
}
