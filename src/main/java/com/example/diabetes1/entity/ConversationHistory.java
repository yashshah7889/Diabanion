package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Stores the last N AI exchanges per user so the AI can reference them in the next call.
 * Keeps the AI from feeling stateless — it "remembers" what it said earlier today.
 *
 * role = "user"      → a summary of what the user asked (meal description + context)
 * role = "assistant" → the full AI response text
 *
 * We store a summary for the user side (not the 500-token context blob) because
 * injecting the full context twice would balloon token usage. The AI response is
 * stored in full since it's already compact (max 220 words per our system prompt).
 */
@Entity
@Table(name = "conversation_history")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConversationHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // "user" or "assistant"
    @Column(nullable = false, length = 20)
    private String role;

    // user side: brief summary like "PRE_MEAL LUNCH | rice and dal | going for a walk after"
    // assistant side: full AI advice text
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    // PRE_MEAL | POST_MEAL | BEDTIME — so history can be filtered by context type if needed
    @Column(name = "context_type", length = 20)
    private String contextType;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;
}
