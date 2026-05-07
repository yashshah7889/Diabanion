package com.example.diabetes1.dto;

import com.example.diabetes1.entity.ActivityLevel;
import com.example.diabetes1.entity.DietType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserResponseDto {

    private Long id;
    private String name;
    private String email;
    private Integer insulinToCarbRatio;
    private Integer targetGlucose;
    private Double weightKg;
    private ActivityLevel activityLevel;
    private DietType dietType;
}
