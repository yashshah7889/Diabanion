package com.example.diabetes1.repository;

import com.example.diabetes1.entity.InsulinDose;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InsulinDoseRepository extends JpaRepository<InsulinDose, Long> {

    Optional<InsulinDose> findTopByUserIdOrderByDoseTimeDesc(Long userId);
    List<InsulinDose> findByUserIdAndInsulinTypeAndDoseTimeAfter(
            Long userId, com.example.diabetes1.entity.InsulinType type, java.time.LocalDateTime after);
    List<InsulinDose> findByUserIdAndDoseTimeAfter(Long userId, java.time.LocalDateTime after);
}
