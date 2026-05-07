package com.example.diabetes1.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Email
    private String email;

    // how many grams of carbs 1 unit of insulin covers for this person, e.g. 15 means 1:15
    private Integer insulinToCarbRatio;

    // target glucose in mmol/L, e.g. 6
    private Integer targetGlucose;

    // body weight in kilograms — used to calculate protein and carb targets
    @Positive
    private Double weightKg;

    // how active the person is — affects daily carb and protein targets
    @Enumerated(EnumType.STRING)
    private ActivityLevel activityLevel;

    // global dietary restriction — applies across all meals
    // meal-specific food preferences are stored in UserFoodPreference
    @Enumerated(EnumType.STRING)
    private DietType dietType;
}
