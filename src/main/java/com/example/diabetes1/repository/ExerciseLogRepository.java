package com.example.diabetes1.repository;

import com.example.diabetes1.entity.ExerciseLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExerciseLogRepository extends JpaRepository<ExerciseLog, Long> {

    Optional<ExerciseLog> findTopByUserIdOrderByLoggedAtDesc(Long userId);

    List<ExerciseLog> findByUserIdAndLoggedAtAfterOrderByLoggedAtDesc(Long userId, LocalDateTime after);
}
