package com.example.diabetes1.repository;

import com.example.diabetes1.entity.NightLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface NightLogRepository extends JpaRepository<NightLog, Long> {

    // check if today's morning entry already exists
    Optional<NightLog> findByUserIdAndLogDate(Long userId, LocalDate logDate);

    // all night logs for a user after a given date — used for pattern analysis
    List<NightLog> findByUserIdAndLogDateAfter(Long userId, LocalDate since);

    // how many nights had a low in the last N days
    long countByUserIdAndHadNightLowTrueAndLogDateAfter(Long userId, LocalDate since);

    // how many nights had a high in the last N days
    long countByUserIdAndHadNightHighTrueAndLogDateAfter(Long userId, LocalDate since);

    // average wake-up glucose across recent morning logs
    @Query("SELECT AVG(n.wakeUpGlucose) FROM NightLog n WHERE n.user.id = :userId AND n.logDate > :since")
    Double averageWakeUpGlucoseSince(@Param("userId") Long userId, @Param("since") LocalDate since);
}
