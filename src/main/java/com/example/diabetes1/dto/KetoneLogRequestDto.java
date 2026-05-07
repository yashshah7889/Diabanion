package com.example.diabetes1.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class KetoneLogRequestDto {

    @NotNull
    private Long userId;

    @NotNull
    @DecimalMin(value = "0.0", message = "Ketone value cannot be negative")
    @DecimalMax(value = "30.0", message = "Ketone value cannot exceed 30.0 mmol/L")
    private Double ketoneValue;

    private String notes;
}
