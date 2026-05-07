package com.example.diabetes1.dto;

import com.example.diabetes1.entity.MealType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class MealLogResponseDto {

    private Long id;
    private String mealName;
    private LocalDateTime mealTime;
    private MealType mealType;
    private Double carbsGrams;
    private Double proteinGrams;
    private String notes;
}
