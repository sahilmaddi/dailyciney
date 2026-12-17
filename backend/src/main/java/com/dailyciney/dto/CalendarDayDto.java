package com.dailyciney.dto;

import java.time.LocalDate;

public record CalendarDayDto(
        LocalDate date,
        long movieCount
) {
}
