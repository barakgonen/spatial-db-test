package com.aistracker.queryresultsmanager;

import com.aistracker.common.sector.CameraFovAnalysis;
import com.aistracker.common.sector.RadarZoneAnalysis;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/analysis")
public class AnalysisStatusController {

    private final CameraFovResultCorrelator cameraFovCorrelator;
    private final RadarZoneResultCorrelator radarZoneCorrelator;

    public AnalysisStatusController(CameraFovResultCorrelator cameraFovCorrelator,
                                     RadarZoneResultCorrelator radarZoneCorrelator) {
        this.cameraFovCorrelator = cameraFovCorrelator;
        this.radarZoneCorrelator = radarZoneCorrelator;
    }

    @GetMapping("/camera-fov/status")
    public Map<String, CameraFovAnalysis> cameraFovStatus() {
        return cameraFovCorrelator.lastAnalysisByCamera();
    }

    @GetMapping("/radar-zones/status")
    public Map<String, RadarZoneAnalysis> radarZoneStatus() {
        return radarZoneCorrelator.lastAnalysisByZone();
    }
}
