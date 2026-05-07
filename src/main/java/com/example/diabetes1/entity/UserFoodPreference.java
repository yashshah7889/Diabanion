package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
    name = "user_food_preferences",
    uniqueConstraints = @UniqueConstraint(
        columnNames = {"user_id", "meal_type"},
        name = "uq_preference_user_meal"
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserFoodPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // which meal slot this preference applies to
    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false)
    private MealType mealType;

    // foods the user enjoys and wants suggested — free text, comma-separated is fine
    // e.g. "oats, banana, peanut butter, eggs"
    @Column(length = 500)
    private String preferredFoods;

    // foods to exclude — allergies, intolerances, dislikes, religious restrictions
    // e.g. "gluten, dairy, onion"
    @Column(length = 500)
    private String avoidFoods;

    // regional or style preference — e.g. "South Indian", "Mediterranean", "Continental"
    @Column(length = 200)
    private String cuisinePreference;

    // any extra context the AI should know for this meal slot
    @Column(length = 500)
    private String notes;
}
