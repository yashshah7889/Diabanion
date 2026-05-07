package com.example.diabetes1.dto;

import com.example.diabetes1.entity.MealType;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class FoodPreferenceRequestDto {

    // which meal slot these preferences apply to
    @NotNull
    private MealType mealType;

    // what the user likes to eat at this meal — free text
    // e.g. "oats, eggs, whole wheat toast, banana"
    private String preferredFoods;

    // what to exclude — allergies, intolerances, religious rules, dislikes
    // e.g. "gluten, processed sugar, dairy"
    private String avoidFoods;

    // regional or style preference — e.g. "South Indian", "Mediterranean"
    private String cuisinePreference;

    // any extra context for this meal slot
    private String notes;
}
