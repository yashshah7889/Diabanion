package com.example.diabetes1.repository;

import com.example.diabetes1.entity.BedtimeLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface BedtimeLogRepository extends JpaRepository<BedtimeLog, Long> {

    // deduplication — one log per user per night
    Optional<BedtimeLog> findByUserIdAndLogDate(Long userId, LocalDate logDate);

    // most recent bedtime log for a user
    Optional<BedtimeLog> findTopByUserIdOrderByLogDateDesc(Long userId);

    // all historical logs — used for sleep prediction model
    List<BedtimeLog> findByUserIdOrderByLogDateDesc(Long userId);
}
