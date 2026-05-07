package com.example.diabetes1.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
public class NightLogRequestDto {

    @NotNull
    private Long userId;

    // glucose reading the moment they woke up — required, it's the anchor measurement
    @NotNull
    @DecimalMin(value = "1.5", message = "Wake-up glucose must be at least 1.5 mmol/L")
    @DecimalMax(value = "33.3", message = "Wake-up glucose cannot exceed 33.3 mmol/L")
    private Double wakeUpGlucose;

    // did glucose go LOW overnight? — required yes/no
    @NotNull
    private Boolean hadNightLow;

    // if yes to above — approximate lowest reading (from CGM app or memory)
    @DecimalMin(value = "1.0", message = "Night low value must be at least 1.0 mmol/L")
    @DecimalMax(value = "33.3", message = "Night low value cannot exceed 33.3 mmol/L")
    private Double nightLowValue;

    // how many times they woke up or manually checked overnight
    @PositiveOrZero
    private Integer numberOfWakeUps;

    // did glucose go HIGH overnight? — required yes/no
    @NotNull
    private Boolean hadNightHigh;

    // if yes to above — approximate highest reading
    @DecimalMin(value = "1.5", message = "Night high value must be at least 1.5 mmol/L")
    @DecimalMax(value = "33.3", message = "Night high value cannot exceed 33.3 mmol/L")
    private Double nightHighValue;

    private String notes;
}
