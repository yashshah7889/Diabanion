package com.example.diabetes1.repository;

import com.example.diabetes1.entity.KetoneReading;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface KetoneReadingRepository extends JpaRepository<KetoneReading, Long> {

    Optional<KetoneReading> findTopByUserIdOrderByRecordedAtDesc(Long userId);
    java.util.List<KetoneReading> findByUserIdAndRecordedAtAfter(Long userId, java.time.LocalDateTime after);
}
