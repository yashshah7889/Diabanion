package com.example.diabetes1.dto;

import lombok.*;
import java.util.List;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CgmSyncResponseDto {
    private int newReadingsSaved;
    private int totalReadingsLast24h;
    private List<CgmHourlyStatsDto> hourly;
}
