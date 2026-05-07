package com.example.diabetes1.repository;

import com.example.diabetes1.entity.CgmReading;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CgmReadingRepository extends JpaRepository<CgmReading, Long> {
    Optional<CgmReading> findByUserIdAndRecordedAt(Long userId, Instant recordedAt);
    Optional<CgmReading> findTopByUserIdOrderByRecordedAtDesc(Long userId);
    List<CgmReading> findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(Long userId, Instant after);
    List<CgmReading> findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(Long userId, Instant after);
    List<CgmReading> findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(Long userId, Instant start, Instant end);
    long countByUserIdAndGlucoseMmolLessThanAndRecordedAtAfter(Long userId, double threshold, Instant after);
    long countByUserIdAndGlucoseMmolGreaterThanAndRecordedAtAfter(Long userId, double threshold, Instant after);

    @org.springframework.data.jpa.repository.Query(
        "SELECT AVG(c.glucoseMmol) FROM CgmReading c WHERE c.userId = :userId AND c.recordedAt >= :since")
    Double averageGlucoseSince(@org.springframework.data.repository.query.Param("userId") Long userId,
                               @org.springframework.data.repository.query.Param("since") Instant since);
}
