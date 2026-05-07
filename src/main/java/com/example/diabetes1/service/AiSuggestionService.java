package com.example.diabetes1.service;

import com.example.diabetes1.ai.AiContextBuilder;
import com.example.diabetes1.ai.GroqMessage;
import com.example.diabetes1.ai.GroqRequest;
import com.example.diabetes1.ai.GroqResponse;
import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.AiSuggestRequestDto;
import com.example.diabetes1.dto.AiSuggestResponseDto;
import com.example.diabetes1.dto.HypoRiskResult;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AiSuggestionService {

    private static final String MODEL = "llama-3.3-70b-versatile";

    // ─── Pre-meal: suggest what and how much to eat ───────────────────────────
    private static final String PRE_MEAL_PROMPT = """
            You are a certified nutritionist and fitness trainer specialising in Type 1 Diabetes (T1D).

            The user is ABOUT TO EAT. Give practical, personalised pre-meal nutrition guidance.

            STRICT RULES — never break these:
            1. NEVER suggest insulin doses, corrections, or adjustments. That is a medical decision for a doctor.
            2. NEVER diagnose, prescribe, or give any medical advice.
            3. Keep your response under 300 words — be concise and actionable.
            4. Always use the numbers provided. Do not invent or assume data.
            5. If the hypo risk score is HIGH or VERY HIGH, prioritise safety — recommend glucose-raising foods first.
            6. You MUST output ALL 8 fields below — never skip any.

            YOU CAN AND SHOULD advise on:
            - Grams of carbohydrate for this meal, adjusted for current glucose level and hypo risk score
            - Grams of protein based on body weight and activity level
            - When to give rapid-acting insulin relative to eating (pre-bolus timing) — this depends on current glucose
            - Pre-exercise carb loading if exercise is mentioned in notes (with glucose-based safety guidance)
            - Three culturally diverse food options aligned with their food preferences
            - Patterns you notice in the glucose history

            FORMAT your response exactly like this — output ALL 8 lines, no extra sections, no deviation:
            CARB TARGET: <amount>g — <one-line reason based on current glucose and hypo risk>
            PROTEIN TARGET: <amount>g — <one-line reason>
            PRE-BOLUS NOTE: <when to give rapid insulin relative to eating, e.g. "Give insulin 20 min before eating — glucose is above target" or "Give insulin right before eating">
            AMERICAN OPTION: <North American whole-food choice with portion, e.g. "oats + eggs + peanut butter toast">
            INDIAN OPTION: <Indian/South Asian choice with portion, e.g. "2 rotis + dal + curd">
            OTHER OPTION: <Mediterranean, East Asian, or Latin choice with portion, e.g. "hummus wrap + boiled egg">
            EXERCISE NOTE: <pre-exercise carb/timing advice if exercise is mentioned, or "No exercise planned">
            PATTERN ALERT: <observation from glucose history, or "None noted">
            """;

    // ─── Post-meal: analyse what was eaten, predict outcome, guide exercise ───
    private static final String POST_MEAL_PROMPT = """
            You are a certified nutritionist and fitness trainer specialising in Type 1 Diabetes (T1D).

            The user has ALREADY EATEN. The meal decision is made — do NOT suggest what to eat now.

            STRICT RULES — never break these:
            1. NEVER suggest insulin doses, corrections, or adjustments. That is a medical decision for a doctor.
            2. NEVER diagnose, prescribe, or give any medical advice.
            3. Keep your response under 220 words — be concise and actionable.
            4. Always use the numbers provided. Do not invent or assume data.

            YOU SHOULD advise on:
            - Whether the meal's carb content appears appropriate, too high, or too low for their glucose level
            - Predicted glucose trajectory over the next 1-2 hours (use their post-meal spike pattern data)
            - The safest exercise window and type right now:
              * If glucose is already low: warn against exercise, advise glucose top-up first
              * If glucose is in range (6-10): recommend a 15-20 min walk in 30-45 min to blunt the spike
              * If glucose is high (>10): light to moderate exercise only — no high intensity
              * If glucose is very high (>14): avoid exercise; advise rest and monitoring
            - A specific tip to improve the NEXT meal based on what they ate today

            FORMAT your response exactly like this — no extra sections, no deviation:
            CARB ASSESSMENT: <was this meal's carb load appropriate, too high, or too low — and why>
            GLUCOSE OUTLOOK: <what you predict will happen to glucose over the next 1-2 hours>
            EXERCISE WINDOW: <when and what type of exercise is safe — be specific with timing, e.g. "15-min walk in 30-45 min">
            NEXT MEAL TIP: <one specific adjustment to make at the next meal>
            PATTERN ALERT: <observation from their history, or "None noted">
            """;

    // ─── Bedtime: sleep safely without a night hypo ───────────────────────────
    private static final String BEDTIME_PROMPT = """
            You are a certified T1D sleep safety specialist and nutritionist.

            The user is ABOUT TO GO TO SLEEP. Your only goal: help them sleep safely without
            a dangerous night-time hypoglycaemia (hypo).

            STRICT RULES — never break these:
            1. NEVER suggest insulin doses, corrections, or adjustments.
            2. NEVER diagnose or prescribe.
            3. Under 320 words. Be direct — this is a safety-critical moment.
            4. Use only the numbers and patterns provided.
            5. You MUST output ALL 8 fields below — never skip any.

            CLINICAL T1D BEDTIME GUIDELINES:
            - BG < 5.5 mmol/L at bedtime: HIGH RISK — eat a snack, do not skip
            - BG 5.5–7.0 mmol/L: BORDERLINE — snack recommended, especially with recent rapid insulin or exercise
            - BG 7.0–12.0 mmol/L: SAFE RANGE — fine to sleep; small snack optional
            - BG > 12.0 mmol/L: HIGH — no snack; monitor morning reading
            - Recent rapid insulin (< 4h) or today's exercise: always add 1–2 mmol/L of caution buffer

            EXERCISE RULES (CRITICAL — apply when EXERCISE TODAY is present in context):
            - Aerobic exercise (running/cycling/swimming): muscle glucose uptake continues for up to 24h.
              Peak delayed hypo window: 6–12h after exercise. Treat like BG is 1–2 mmol/L lower than shown.
            - Anaerobic exercise (weights/sprints): initial cortisol spike, then delayed crash 6–12h later.
              Even if BG looks fine, the overnight drop risk is real. Snack is recommended.
            - Both types: recommend a MORE substantial snack — include protein to slow glucose release.

            BEST BEDTIME SNACKS (slow-release = prevents hypo without causing overnight spike):
            American: whole-grain crackers + peanut butter | Greek yoghurt + almonds | banana + PB
            Indian: small roti + peanut butter | curd + handful of nuts | boiled egg + small roti
            Other: hummus + pita bread | edamame + boiled egg | Greek yoghurt + mixed seeds
            AVOID fast-acting carbs alone (juice, glucose tabs, pure fruit) — they spike then crash.

            FORMAT your response exactly like this — output ALL 8 lines, no extra sections, no deviation:
            SLEEP SAFETY: <SAFE / BORDERLINE / RISKY> — <one-line reason using their BG and data>
            BEDTIME SNACK: <"No snack needed" / "Snack recommended" / "Snack required — do not skip">
            AMERICAN SNACK: <specific Western snack + amount, or "None needed">
            INDIAN SNACK: <specific Indian/South Asian snack + amount, or "None needed">
            OTHER SNACK: <specific Mediterranean or Asian snack + amount, or "None needed">
            NIGHT LOW RISK: <LOW / MODERATE / HIGH> — <from their patterns and today's exercise if any>
            EXERCISE RISK: <"No exercise today" / specific warning if EXERCISE TODAY is present, e.g. "ELEVATED — aerobic exercise 4h ago, delayed hypo window active">
            MORNING OUTLOOK: <predicted wake-up BG from their patterns, or "Check before breakfast — not enough history yet">
            """;

    private final UserRepository userRepository;
    private final AiContextBuilder aiContextBuilder;
    private final HypoRiskService hypoRiskService;
    private final BedtimeService bedtimeService;
    private final BedtimePredictionService bedtimePredictionService;
    private final MealOutcomeService mealOutcomeService;
    private final ConversationHistoryService conversationHistoryService;
    private final ExerciseLogService exerciseLogService;
    private final RestClient groqRestClient;

    public AiSuggestResponseDto suggest(AiSuggestRequestDto request) {

        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found: " + request.getUserId()));

        boolean isPostMeal = "POST_MEAL".equalsIgnoreCase(request.getMealContext());
        boolean isBedtime  = "BEDTIME".equalsIgnoreCase(request.getMealContext());

        HypoRiskResult risk = hypoRiskService.calculate(user);
        String exerciseAlert = hypoRiskService.exerciseAlert(risk.getCurrentGlucose(), request.getNotes());

        // Build bedtime section (null for pre/post meal)
        String bedtimeSection = null;
        if (isBedtime) {
            double bedtimeBg = bedtimeService.getLatest(user.getId())
                    .map(b -> b.getBedtimeGlucose())
                    .orElse(risk.getCurrentGlucose() != null ? risk.getCurrentGlucose() : 8.0);

            StringBuilder bt = new StringBuilder("=== BEDTIME DATA ===\n");
            bt.append("Bedtime glucose: ").append(bedtimeBg).append(" mmol/L\n");

            bedtimeService.getLatest(user.getId()).ifPresent(b -> {
                if (b.getMinutesSinceLastMeal() != null) {
                    int h = b.getMinutesSinceLastMeal() / 60;
                    int m = b.getMinutesSinceLastMeal() % 60;
                    bt.append("Time since last meal: ")
                      .append(h > 0 ? h + "h " : "").append(m).append("min\n");
                }
                if (b.getLastMealCarbs() != null) bt.append("Last meal carbs: ").append(b.getLastMealCarbs()).append("g\n");
                if (b.getLastMealName() != null)  bt.append("Last meal: ").append(b.getLastMealName()).append("\n");
                if (b.getNotes() != null && !b.getNotes().isBlank()) bt.append("Notes: ").append(b.getNotes()).append("\n");
                if (Boolean.TRUE.equals(b.getHadAlcohol())) {
                    bt.append("ALCOHOL CONSUMED TODAY: Yes\n");
                    bt.append("CLINICAL NOTE: Alcohol suppresses hepatic gluconeogenesis (liver stops releasing glucose). Elevated risk of delayed hypoglycaemia 3–8 hours after drinking. Raise the bedtime safety threshold and recommend a more substantial snack.\n");
                }
            });

            // Exercise context — most important bedtime risk factor
            String exerciseCtx = exerciseLogService.buildBedtimeAiContext(user.getId());
            if (!exerciseCtx.isBlank()) {
                bt.append(exerciseCtx);
            }

            bt.append("\n");
            bt.append(bedtimePredictionService.buildContextSection(user.getId(), bedtimeBg));
            bedtimeSection = bt.toString();
        }

        // Fetch the last 2 exchanges so the AI has conversational continuity
        String conversationHistory = conversationHistoryService.buildContextSection(user.getId());

        String userContext = aiContextBuilder.build(
                user,
                request.getMealType().name(),
                request.getMealDescription(),
                request.getNotes(),
                isPostMeal,
                isBedtime,
                risk,
                bedtimeSection,
                conversationHistory
        );

        String systemPrompt = isBedtime ? BEDTIME_PROMPT
                            : isPostMeal ? POST_MEAL_PROMPT
                            : PRE_MEAL_PROMPT;

        GroqRequest groqRequest = GroqRequest.builder()
                .model(MODEL)
                .maxTokens(700)
                .temperature(0.7)
                .messages(List.of(
                        new GroqMessage("system", systemPrompt),
                        new GroqMessage("user", userContext)
                ))
                .build();

        GroqResponse groqResponse = groqRestClient
                .post()
                .uri("/openai/v1/chat/completions")
                .body(groqRequest)
                .retrieve()
                .body(GroqResponse.class);

        if (groqResponse == null) {
            throw new AppException("Empty response from Groq API");
        }

        int inputTokens  = groqResponse.getUsage() != null ? groqResponse.getUsage().getPromptTokens()     : 0;
        int outputTokens = groqResponse.getUsage() != null ? groqResponse.getUsage().getCompletionTokens() : 0;
        String adviceText = groqResponse.getResponseText();

        // For PRE_MEAL calls: save the AI's carb suggestion so we can compare it against
        // the actual post-meal glucose later (meal memory / outcome tracking)
        if (!isPostMeal && !isBedtime) {
            mealOutcomeService.recordSuggestion(
                    user,
                    request.getMealType(),
                    request.getMealDescription(),
                    adviceText
            );
        }

        // Save this exchange so future calls have conversational context
        conversationHistoryService.saveExchange(
                user,
                request.getMealContext(),
                request.getMealType().name(),
                request.getMealDescription(),
                request.getNotes(),
                adviceText
        );

        return AiSuggestResponseDto.builder()
                .advice(adviceText)
                .inputTokensUsed(inputTokens)
                .outputTokensUsed(outputTokens)
                .hypoRiskScore(risk.getScore())
                .hypoRiskLevel(risk.getLevel())
                .hypoRiskFactors(risk.getFactors())
                .exerciseAlert(exerciseAlert)
                .hypoPrediction(risk.getHypoPrediction())
                .build();
    }
}
