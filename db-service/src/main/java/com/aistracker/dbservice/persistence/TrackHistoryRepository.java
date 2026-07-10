package com.aistracker.dbservice.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TrackHistoryRepository extends JpaRepository<TrackHistoryEntity, Long> {
}
