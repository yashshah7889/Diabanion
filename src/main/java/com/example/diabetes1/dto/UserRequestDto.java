package com.example.diabetes1.dto;

import com.example.diabetes1.entity.ActivityLevel;
import com.example.diabetes1.entity.DietType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserRequestDto {

    @NotBlank
    private String name;

    @Email
    private String email;

    // 1 unit of insulin covers this many grams of carbs (personal ratio)
    @Positive
    private Integer insulinToCarbRatio;

    // desired blood glucose target in mmol/L
    @Positive
    private Integer targetGlucose;

    // body weight in kg — required for carb and protein calculations
    @NotNull
    @Positive
    private Double weightKg;

    // how active this person is daily
    @NotNull
    private ActivityLevel activityLevel;

    // global dietary type — vegetarian, vegan, etc.
    // meal-specific preferences are set separately via POST /users/{id}/food-preferences
    private DietType dietType;
}
