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
}
