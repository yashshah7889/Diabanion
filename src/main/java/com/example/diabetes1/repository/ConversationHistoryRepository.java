package com.example.diabetes1.repository;

import com.example.diabetes1.entity.ConversationHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConversationHistoryRepository extends JpaRepository<ConversationHistory, Long> {

    // last 4 records = 2 full exchanges (user + assistant each) — ordered oldest first for natural flow
    @Query("SELECT c FROM ConversationHistory c WHERE c.user.id = :userId " +
           "ORDER BY c.recordedAt DESC LIMIT 4")
    List<ConversationHistory> findLast4ByUserId(@Param("userId") Long userId);

    // count total records for a user — used to decide if pruning is needed
    long countByUserId(Long userId);

    // delete oldest records beyond the cap — keeps table lean without a scheduled job
    @Modifying
    @Query(value = "DELETE FROM conversation_history WHERE user_id = :userId " +
                   "AND id NOT IN (SELECT id FROM conversation_history " +
                   "WHERE user_id = :userId ORDER BY recorded_at DESC LIMIT 20)",
           nativeQuery = true)
    void pruneOldest(@Param("userId") Long userId);
}
