package com.example.diabetes1.dto;

import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CgmHourlyStatsDto {
    private String label;    // e.g. "May 01 · 14:00 EST"
    private double lowMmol;
    private double highMmol;
    private double avgMmol;
    private int count;
}
