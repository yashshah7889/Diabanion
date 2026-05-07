package com.example.diabetes1.repository;

import com.example.diabetes1.entity.BedtimeAutoAdvice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface BedtimeAutoAdviceRepository extends JpaRepository<BedtimeAutoAdvice, Long> {
    Optional<BedtimeAutoAdvice> findTopByUserIdOrderByGeneratedAtDesc(Long userId);
}
