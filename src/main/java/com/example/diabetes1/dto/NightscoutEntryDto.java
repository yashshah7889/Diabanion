package com.example.diabetes1.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class NightscoutEntryDto {
    private int sgv;          // mg/dL
    private long date;        // epoch milliseconds
    private String direction; // Flat, SingleUp, DoubleUp, SingleDown, DoubleDown, etc.
}
