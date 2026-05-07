package com.example.diabetes1.service;

import com.example.diabetes1.entity.ConversationHistory;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.ConversationHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;

/**
 * Stores and retrieves per-user AI conversation history.
 *
 * WHY NOT STORE THE FULL CONTEXT?
 *   The user-side context is 500+ tokens of structured data. Injecting it back
 *   into the next call would roughly double token usage per request. Instead,
 *   we store a compact summary like "PRE_MEAL LUNCH | rice and dal | walk after"
 *   — enough for the AI to follow the conversation thread without the cost.
 *
 * HOW IT'S USED:
 *   Before building the AI context, we fetch the last 4 records (2 exchanges).
 *   These are injected as a "=== CONVERSATION HISTORY ===" section in the prompt.
 *   The AI can then reference what it previously advised in the same session.
 */
@Service
@RequiredArgsConstructor
public class ConversationHistoryService {

    // never store more than this many records per user — keeps the table lean
    private static final int MAX_RECORDS_PER_USER = 20;

    private final ConversationHistoryRepository historyRepository;

    /**
     * Saves one user message + one assistant reply as a pair.
     * Prunes oldest records if the user exceeds MAX_RECORDS_PER_USER.
     */
    @Transactional
    public void saveExchange(User user, String mealContext, String mealType,
                             String mealDescription, String notes, String aiResponse) {
        LocalDateTime now = LocalDateTime.now();

        // user-side: compact summary (not the full context blob)
        String userSummary = buildUserSummary(mealContext, mealType, mealDescription, notes);

        historyRepository.save(ConversationHistory.builder()
                .user(user).role("user")
                .content(userSummary)
                .contextType(mealContext)
                .recordedAt(now)
                .build());

        historyRepository.save(ConversationHistory.builder()
                .user(user).role("assistant")
                .content(aiResponse)
                .contextType(mealContext)
                .recordedAt(now.plusNanos(1)) // ensure assistant sorts after user
                .build());

        // prune if over cap
        if (historyRepository.countByUserId(user.getId()) > MAX_RECORDS_PER_USER) {
            historyRepository.pruneOldest(user.getId());
        }
    }

    /**
     * Builds the conversation history section for injection into the AI context.
     * Returns an empty string if no history exists.
     */
    public String buildContextSection(Long userId) {
        List<ConversationHistory> records = historyRepository.findLast4ByUserId(userId);
        if (records.isEmpty()) return "";

        // findLast4 returns newest first — reverse for natural reading order
        List<ConversationHistory> ordered = new java.util.ArrayList<>(records);
        Collections.reverse(ordered);

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        StringBuilder sb = new StringBuilder("=== TODAY'S CONVERSATION HISTORY ===\n");
        sb.append("(what the AI advised earlier — use this for continuity)\n\n");

        for (ConversationHistory record : ordered) {
            String timeStr = record.getRecordedAt().format(fmt);
            if ("user".equals(record.getRole())) {
                sb.append("[").append(timeStr).append("] You asked: ").append(record.getContent()).append("\n");
            } else {
                sb.append("[").append(timeStr).append("] AI advised:\n").append(record.getContent()).append("\n");
            }
            sb.append("\n");
        }

        return sb.toString();
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private String buildUserSummary(String mealContext, String mealType,
                                    String mealDescription, String notes) {
        StringBuilder s = new StringBuilder();
        s.append(mealContext).append(" | ").append(mealType).append(" | ").append(mealDescription);
        if (notes != null && !notes.isBlank()) {
            s.append(" | notes: ").append(notes);
        }
        return s.toString();
    }
}
