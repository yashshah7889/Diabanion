package com.example.diabetes1.repository;

import com.example.diabetes1.entity.GlucoseReading;
import com.example.diabetes1.entity.GlucoseStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface GlucoseReadingRepository extends JpaRepository<GlucoseReading, Long> {

    // single most recent reading
    Optional<GlucoseReading> findTopByUserIdOrderByReadingTimeDesc(Long userId);

    // last 5 readings — used to calculate recent trend direction
    List<GlucoseReading> findTop5ByUserIdOrderByReadingTimeDesc(Long userId);

    // all readings after a point in time — used for 2h window and pattern analysis
    @Query("SELECT g FROM GlucoseReading g WHERE g.user.id = :userId AND g.readingTime >= :since ORDER BY g.readingTime DESC")
    List<GlucoseReading> findReadingsSince(@Param("userId") Long userId, @Param("since") LocalDateTime since);

    // readings within a specific time window — used for post-meal spike detection
    @Query("SELECT g FROM GlucoseReading g WHERE g.user.id = :userId AND g.readingTime BETWEEN :start AND :end ORDER BY g.readingTime DESC")
    List<GlucoseReading> findReadingsBetween(@Param("userId") Long userId,
                                             @Param("start") LocalDateTime start,
                                             @Param("end") LocalDateTime end);

    // count readings with a specific glucose status after a point in time
    long countByUserIdAndGlucoseStatusAndReadingTimeAfter(Long userId, GlucoseStatus status, LocalDateTime since);

    // average glucose value after a point in time
    @Query("SELECT AVG(g.glucoseValue) FROM GlucoseReading g WHERE g.user.id = :userId AND g.readingTime >= :since")
    Double averageGlucoseSince(@Param("userId") Long userId, @Param("since") LocalDateTime since);
}
