package com.example.diabetes1.dto;

import com.example.diabetes1.entity.MealType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AiSuggestRequestDto {

    @NotNull
    private Long userId;

    // What kind of meal — BREAKFAST, LUNCH, DINNER, SNACK
    @NotNull
    private MealType mealType;

    // Brief description of what they plan to eat, e.g. "rice and chicken curry"
    @NotBlank
    private String mealDescription;

    // PRE_MEAL = about to eat (suggest carbs/protein/tips)
    // POST_MEAL = already ate (analyse outcome, predict trajectory, advise exercise timing)
    // Defaults to PRE_MEAL if omitted
    private String mealContext = "PRE_MEAL";

    // Optional — any extra context e.g. "going for a walk after", "feeling tired"
    private String notes;
}
