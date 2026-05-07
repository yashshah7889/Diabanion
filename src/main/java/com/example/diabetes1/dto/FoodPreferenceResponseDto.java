package com.example.diabetes1.dto;

import com.example.diabetes1.entity.MealType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FoodPreferenceResponseDto {

    private Long id;
    private MealType mealType;
    private String preferredFoods;
    private String avoidFoods;
    private String cuisinePreference;
    private String notes;
}
