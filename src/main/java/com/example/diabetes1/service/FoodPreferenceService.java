package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.FoodPreferenceRequestDto;
import com.example.diabetes1.dto.FoodPreferenceResponseDto;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.entity.UserFoodPreference;
import com.example.diabetes1.repository.FoodPreferenceRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FoodPreferenceService {

    private final FoodPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;

    /**
     * Upsert — creates the preference for this meal type if it doesn't exist,
     * or updates it if it does. The user only ever has one preference row per meal type.
     */
    @Transactional
    public FoodPreferenceResponseDto upsert(Long userId, FoodPreferenceRequestDto request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));

        // find existing row for this user + meal type, or start fresh
        UserFoodPreference pref = preferenceRepository
                .findByUserIdAndMealType(userId, request.getMealType())
                .orElse(UserFoodPreference.builder().user(user).mealType(request.getMealType()).build());

        // overwrite whichever fields were provided
        pref.setPreferredFoods(request.getPreferredFoods());
        pref.setAvoidFoods(request.getAvoidFoods());
        pref.setCuisinePreference(request.getCuisinePreference());
        pref.setNotes(request.getNotes());

        return toResponse(preferenceRepository.save(pref));
    }

    public List<FoodPreferenceResponseDto> getAllForUser(Long userId) {
        userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));
        return preferenceRepository.findByUserId(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private FoodPreferenceResponseDto toResponse(UserFoodPreference p) {
        return FoodPreferenceResponseDto.builder()
                .id(p.getId())
                .mealType(p.getMealType())
                .preferredFoods(p.getPreferredFoods())
                .avoidFoods(p.getAvoidFoods())
                .cuisinePreference(p.getCuisinePreference())
                .notes(p.getNotes())
                .build();
    }
}
