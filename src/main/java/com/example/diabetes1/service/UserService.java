package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.UserRequestDto;
import com.example.diabetes1.dto.UserResponseDto;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;

    @Transactional
    public UserResponseDto create(UserRequestDto request) {
        User user = User.builder()
                .name(request.getName())
                .email(request.getEmail())
                .insulinToCarbRatio(request.getInsulinToCarbRatio())
                .targetGlucose(request.getTargetGlucose())
                .weightKg(request.getWeightKg())
                .activityLevel(request.getActivityLevel())
                .dietType(request.getDietType())
                .build();

        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    public UserResponseDto getById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new AppException("User not found with id: " + id));
        return toResponse(user);
    }

    private UserResponseDto toResponse(User user) {
        return UserResponseDto.builder()
                .id(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .insulinToCarbRatio(user.getInsulinToCarbRatio())
                .targetGlucose(user.getTargetGlucose())
                .weightKg(user.getWeightKg())
                .activityLevel(user.getActivityLevel())
                .dietType(user.getDietType())
                .build();
    }
}
