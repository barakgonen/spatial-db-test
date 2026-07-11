package com.aistracker.dbservice.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TrackRepository extends JpaRepository<TrackEntity, String> {

    @Query(value = """
            SELECT * FROM tracks
            WHERE ST_Within(geom::geometry, ST_MakeEnvelope(:minLon, :minLat, :maxLon, :maxLat, 4326))
            """, nativeQuery = true)
    List<TrackEntity> findInArea(@Param("minLat") double minLat, @Param("minLon") double minLon,
                                  @Param("maxLat") double maxLat, @Param("maxLon") double maxLon);

    @Query(value = """
            SELECT * FROM tracks
            WHERE ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radiusMeters)
            ORDER BY ST_Distance(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography)
            """, nativeQuery = true)
    List<TrackEntity> findInRadius(@Param("lat") double lat, @Param("lon") double lon,
                                    @Param("radiusMeters") double radiusMeters);

    @Query(value = """
            SELECT * FROM tracks
            ORDER BY geom <-> ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography
            LIMIT :limit
            """, nativeQuery = true)
    List<TrackEntity> findNearest(@Param("lat") double lat, @Param("lon") double lon, @Param("limit") int limit);

    /**
     * ST_Azimuth returns the bearing (radians, 0=North clockwise) from the camera point to each
     * target's geography. The angular wraparound handling (course=0, halfAngleDeg=15 matching
     * bearings in [345,360) u [0,15]) mirrors GeoMath.isWithinCone in memory-service exactly, so
     * both architectures apply the identical cone test.
     */
    @Query(value = """
            SELECT * FROM tracks
            WHERE ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:cameraLon, :cameraLat), 4326)::geography, :maxRangeMeters)
            AND ABS(MOD(CAST(DEGREES(ST_Azimuth(ST_SetSRID(ST_MakePoint(:cameraLon, :cameraLat), 4326)::geography, geom)) - :courseDeg + 540 AS NUMERIC), 360) - 180) <= :halfAngleDeg
            ORDER BY ST_Distance(geom, ST_SetSRID(ST_MakePoint(:cameraLon, :cameraLat), 4326)::geography)
            """, nativeQuery = true)
    List<TrackEntity> findInFieldOfView(@Param("cameraLat") double cameraLat, @Param("cameraLon") double cameraLon,
                                         @Param("courseDeg") double courseDeg, @Param("halfAngleDeg") double halfAngleDeg,
                                         @Param("maxRangeMeters") double maxRangeMeters);

    @Query(value = """
            SELECT * FROM tracks
            WHERE ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:centerLon, :centerLat), 4326)::geography, :maxRangeMeters)
            AND NOT ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:centerLon, :centerLat), 4326)::geography, :minRangeMeters)
            ORDER BY ST_Distance(geom, ST_SetSRID(ST_MakePoint(:centerLon, :centerLat), 4326)::geography)
            """, nativeQuery = true)
    List<TrackEntity> findInRadarZone(@Param("centerLat") double centerLat, @Param("centerLon") double centerLon,
                                       @Param("minRangeMeters") double minRangeMeters, @Param("maxRangeMeters") double maxRangeMeters);
}
